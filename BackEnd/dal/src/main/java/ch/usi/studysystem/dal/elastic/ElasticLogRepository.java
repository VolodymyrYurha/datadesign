package ch.usi.studysystem.dal.elastic;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.db.ElasticService;
import ch.usi.studysystem.domain.logs.LogFilter;
import ch.usi.studysystem.domain.logs.LogRepository;
import ch.usi.studysystem.domain.logs.LogSpan;
import ch.usi.studysystem.domain.logs.LogStats;
import ch.usi.studysystem.domain.logs.RequestLog;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the {@code query-logs} data stream (one document per HTTP request, DB calls as nested {@code spans}).
 *
 * <p>Like the Mongo repositories it builds the request body as JSON and sends it through {@link ElasticService},
 * so every search shows up in the query inspector. The body is built from maps and serialized by Jackson
 * (like {@code JsonSerializer.Serialize} in .NET), so user input is always a JSON string value and can never
 * change the shape of the query. Wildcard characters in the search text are escaped.
 */
@Repository
public class ElasticLogRepository implements LogRepository {

    static final String INDEX = "query-logs";
    /** Elasticsearch refuses from+size above {@code index.max_result_window}. */
    static final int MAX_WINDOW = 10_000;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ElasticService elastic;

    public ElasticLogRepository(ElasticService elastic) {
        this.elastic = elastic;
    }

    @Override
    public Page<RequestLog> search(LogFilter filter, PageRequest page, SortRequest sort) {
        int size = page.isAll() ? PageRequest.MAX_SIZE : page.size();
        int from = (int) Math.min(page.offset(), Math.max(0, MAX_WINDOW - size));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", from);
        body.put("size", size);
        body.put("track_total_hits", true);
        body.put("_source", Map.of("excludes", List.of("spans", "request.body", "response.body")));
        body.put("query", query(filter));
        body.put("sort", sortClause(sort));

        Map<String, Object> response = elastic.search(INDEX, JSON.writeValueAsString(body));
        List<RequestLog> items = hits(response).stream().map(h -> toLog(source(h))).toList();
        return Page.of(items, page, total(response));
    }

    @Override
    public Optional<RequestLog> findByTraceId(String traceId) {
        Map<String, Object> body = Map.of("size", 1, "query", Map.of("term", Map.of("traceId", traceId)));
        return hits(elastic.search(INDEX, JSON.writeValueAsString(body))).stream().findFirst().map(h -> toLog(source(h)));
    }

    @Override
    public LogStats stats(LogFilter filter) {
        Map<String, Object> errors = Map.of("filter", Map.of("bool", Map.of("must_not", List.of(term("outcome", "success")))));
        Map<String, Object> clientErrors = Map.of("filter", term("outcome", "client_error"));
        Map<String, Object> serverErrors = Map.of("filter", term("outcome", "server_error"));
        int bucketMinutes = bucketMinutes(filter.sinceMinutes());

        Map<String, Object> histogram = new LinkedHashMap<>();
        histogram.put("field", "@timestamp");
        histogram.put("fixed_interval", bucketMinutes + "m");
        histogram.put("min_doc_count", 0);
        if (filter.sinceMinutes() != null) {
            // Empty buckets are kept so the chart covers the whole range, not only the hours that have traffic.
            histogram.put("extended_bounds", Map.of("min", "now-" + filter.sinceMinutes() + "m", "max", "now"));
        }

        Map<String, Object> aggs = new LinkedHashMap<>();
        aggs.put("p95", Map.of("percentiles", Map.of("field", "durationMs", "percents", List.of(95))));
        aggs.put("errors", errors);
        aggs.put("dbCalls", Map.of("sum", Map.of("field", "spanCount")));
        aggs.put("slowest", Map.of("max", Map.of("field", "durationMs")));
        aggs.put("perBucket", Map.of("date_histogram", histogram, "aggs", Map.of("client", clientErrors, "server", serverErrors)));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("size", 0);
        body.put("track_total_hits", true);
        body.put("query", query(filter));
        body.put("aggs", aggs);

        Map<String, Object> response = elastic.search(INDEX, JSON.writeValueAsString(body));
        Map<String, Object> a = map(response.get("aggregations"));
        long requests = total(response);
        long errorCount = number(map(a.get("errors")).get("doc_count")).longValue();

        List<LogStats.Bucket> buckets = new ArrayList<>();
        for (Object o : list(map(a.get("perBucket")).get("buckets"))) {
            Map<String, Object> b = map(o);
            buckets.add(new LogStats.Bucket(
                    Instant.ofEpochMilli(number(b.get("key")).longValue()),
                    number(b.get("doc_count")).longValue(),
                    number(map(b.get("client")).get("doc_count")).longValue(),
                    number(map(b.get("server")).get("doc_count")).longValue()));
        }
        Object p95 = map(map(a.get("p95")).get("values")).get("95.0");
        return new LogStats(
                requests,
                p95 == null ? 0 : number(p95).doubleValue(),
                requests == 0 ? 0 : (double) errorCount / requests,
                Math.round(number(map(a.get("dbCalls")).get("value")).doubleValue()),
                Math.round(number(map(a.get("slowest")).get("value")).doubleValue()),
                bucketMinutes,
                buckets);
    }

    /** Width of one histogram bar, chosen so the chart has roughly 24-30 bars for the chosen range. */
    static int bucketMinutes(Integer sinceMinutes) {
        if (sinceMinutes == null) return 24 * 60;
        if (sinceMinutes <= 30) return 1;
        if (sinceMinutes <= 60) return 2;
        if (sinceMinutes <= 6 * 60) return 15;
        if (sinceMinutes <= 24 * 60) return 60;
        if (sinceMinutes <= 7 * 24 * 60) return 6 * 60;
        return 24 * 60;
    }

    // ---------- query building ----------

    static Map<String, Object> query(LogFilter f) {
        List<Object> filters = new ArrayList<>();
        // With `until` both ends are fixed, so paging through the list sees the same rows (no shifting by new requests).
        String end = f.until() == null ? "now" : f.until() + "||";
        if (f.until() != null) {
            Map<String, Object> range = new java.util.LinkedHashMap<>();
            range.put("lte", f.until().toString());
            if (f.sinceMinutes() != null) range.put("gte", end + "-" + f.sinceMinutes() + "m");
            filters.add(Map.of("range", Map.of("@timestamp", range)));
        } else if (f.sinceMinutes() != null) {
            filters.add(Map.of("range", Map.of("@timestamp", Map.of("gte", "now-" + f.sinceMinutes() + "m"))));
        }
        if (f.outcomes() != null && !f.outcomes().isEmpty()) filters.add(Map.of("terms", Map.of("outcome", f.outcomes())));
        if (f.dbs() != null && !f.dbs().isEmpty()) filters.add(Map.of("terms", Map.of("dbs", f.dbs())));
        if (f.methods() != null && !f.methods().isEmpty()) filters.add(Map.of("terms", Map.of("http.method", f.methods())));
        if (f.minDuration() != null) {
            filters.add(Map.of("range", Map.of("durationMs", Map.of("gte", f.minDuration()))));
        }
        if (f.text() != null) filters.add(textClause(f.text()));
        return filters.isEmpty() ? Map.of("match_all", Map.of()) : Map.of("bool", Map.of("filter", filters));
    }

    /**
     * Free text over the whole request, like typing into Kibana: a trace id prefix, a fragment of the route, path or
     * query string, a substring of a raw DB query, or words from the request/response body and the error message.
     * The word searches are fuzzy ({@code fuzziness: AUTO}), so "marcos" still finds "Marco".
     */
    static Map<String, Object> textClause(String text) {
        String pattern = "*" + escapeWildcard(text) + "*";
        List<Object> should = List.of(
                Map.of("prefix", Map.of("traceId", Map.of("value", text.toLowerCase()))),
                Map.of("wildcard", Map.of("http.route", Map.of("value", pattern, "case_insensitive", true))),
                Map.of("wildcard", Map.of("http.path", Map.of("value", pattern, "case_insensitive", true))),
                Map.of("wildcard", Map.of("http.query", Map.of("value", pattern, "case_insensitive", true))),
                fuzzy("request.body", text),
                fuzzy("response.body", text),
                fuzzy("error.message", text),
                Map.of("nested", Map.of("path", "spans", "query", Map.of("bool", Map.of("should", List.of(
                        fuzzy("spans.query", text),
                        // Substring inside the raw query, also inside a Mongo regex like "\\Qlanza\\E" that word search misses.
                        Map.of("wildcard", Map.of("spans.query.keyword", Map.of("value", pattern, "case_insensitive", true)))),
                        "minimum_should_match", 1)))));
        return Map.of("bool", Map.of("should", should, "minimum_should_match", 1));
    }

    private static Map<String, Object> fuzzy(String field, String text) {
        return Map.of("match", Map.of(field, Map.of("query", text, "operator", "and", "fuzziness", "AUTO")));
    }

    private static String escapeWildcard(String s) {
        return s.replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?");
    }

    /** Allow-listed sort fields; anything else falls back to newest first. The trace id breaks ties between pages. */
    static List<Object> sortClause(SortRequest sort) {
        String field = switch (sort.field() == null ? "time" : sort.field()) {
            case "duration" -> "durationMs";
            case "status" -> "http.status";
            case "request" -> "http.route";
            default -> "@timestamp";
        };
        boolean desc = sort.field() == null || sort.descending();
        String order = desc ? "desc" : "asc";
        Map<String, Object> primary = Map.of(field, Map.of("order", order, "unmapped_type", "keyword"));
        return List.of(primary, Map.of("traceId", Map.of("order", "asc", "unmapped_type", "keyword")));
    }

    private static Map<String, Object> term(String field, Object value) {
        return Map.of("term", Map.of(field, value));
    }

    // ---------- mapping ----------

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static List<?> list(Object o) {
        return o instanceof List<?> l ? l : List.of();
    }

    private static Number number(Object o) {
        return o instanceof Number n ? n : 0;
    }

    private static String string(Object o) {
        return o == null ? null : o.toString();
    }

    private static List<Map<String, Object>> hits(Map<String, Object> response) {
        return list(map(response.get("hits")).get("hits")).stream().map(ElasticLogRepository::map).toList();
    }

    private static Map<String, Object> source(Map<String, Object> hit) {
        return map(hit.get("_source"));
    }

    private static long total(Map<String, Object> response) {
        return number(map(map(response.get("hits")).get("total")).get("value")).longValue();
    }

    private static Instant instant(Object o) {
        try {
            return o == null ? null : Instant.parse(o.toString());
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    static RequestLog toLog(Map<String, Object> s) {
        Map<String, Object> http = map(s.get("http"));
        Map<String, Object> error = map(s.get("error"));
        Map<String, Object> user = map(s.get("user"));
        List<LogSpan> spans = list(s.get("spans")).stream().map(o -> toSpan(map(o))).toList();
        return new RequestLog(
                string(s.get("traceId")),
                instant(s.get("@timestamp")),
                string(http.get("method")),
                string(http.get("path")),
                string(http.get("route")),
                string(http.get("query")),
                number(http.get("status")).intValue(),
                number(s.get("durationMs")).longValue(),
                string(s.get("outcome")),
                list(s.get("dbs")).stream().map(Object::toString).toList(),
                number(s.get("spanCount")).intValue(),
                number(s.get("dbDurationMs")).longValue(),
                string(user.get("id")),
                string(user.get("role")),
                string(error.get("type")),
                string(error.get("message")),
                string(map(s.get("app")).get("version")),
                string(map(s.get("request")).get("body")),
                string(map(s.get("response")).get("body")),
                spans);
    }

    private static LogSpan toSpan(Map<String, Object> s) {
        return new LogSpan(
                number(s.get("spanIndex")).intValue(),
                string(s.get("db")),
                string(s.get("operation")),
                string(s.get("language")),
                string(s.get("query")),
                map(s.get("params")),
                number(s.get("durationMs")).longValue(),
                s.get("rows") instanceof Number n ? n.intValue() : null,
                string(s.get("error")),
                instant(s.get("@timestamp")));
    }
}
