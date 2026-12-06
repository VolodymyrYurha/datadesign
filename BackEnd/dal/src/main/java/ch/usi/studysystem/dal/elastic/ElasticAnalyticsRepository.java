package ch.usi.studysystem.dal.elastic;

import ch.usi.studysystem.domain.analytics.AnalyticsRepository;
import ch.usi.studysystem.domain.analytics.AnalyticsRun;
import ch.usi.studysystem.domain.db.ElasticService;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the Spark job's results from the {@code spark-analytics} index (one document per run, written by
 * {@code DataPipeline/spark/query_log_analytics.py}). Searches go through {@link ElasticService}, so they show up in
 * the query inspector like every other DB call.
 */
@Repository
public class ElasticAnalyticsRepository implements AnalyticsRepository {

    static final String INDEX = "spark-analytics";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ElasticService elastic;

    public ElasticAnalyticsRepository(ElasticService elastic) {
        this.elastic = elastic;
    }

    @Override
    public Optional<AnalyticsRun> latest() {
        return first(Map.of("size", 1, "sort", newestFirst(), "query", Map.of("match_all", Map.of())));
    }

    @Override
    public Optional<AnalyticsRun> findById(String runId) {
        return first(Map.of("size", 1, "query", Map.of("term", Map.of("runId", runId))));
    }

    @Override
    public List<AnalyticsRun> recent(int limit) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("size", limit);
        body.put("_source", Map.of("excludes", List.of("sections")));
        body.put("sort", newestFirst());
        return hits(elastic.search(INDEX, JSON.writeValueAsString(body))).stream().map(ElasticAnalyticsRepository::toRun).toList();
    }

    private Optional<AnalyticsRun> first(Map<String, Object> body) {
        return hits(elastic.search(INDEX, JSON.writeValueAsString(body))).stream().findFirst().map(ElasticAnalyticsRepository::toRun);
    }

    private static List<Object> newestFirst() {
        return List.of(Map.of("@timestamp", Map.of("order", "desc", "unmapped_type", "date")));
    }

    // ---------- mapping ----------

    static AnalyticsRun toRun(Map<String, Object> hit) {
        Map<String, Object> s = map(hit.get("_source"));
        Map<String, Object> input = map(s.get("input"));
        Object sections = s.get("sections");
        return new AnalyticsRun(
                string(s.get("runId")),
                instant(s.get("@timestamp")),
                number(s.get("durationMs")).longValue(),
                string(s.get("sparkVersion")),
                string(s.get("master")),
                string(s.get("source")),
                new AnalyticsRun.Input(
                        number(input.get("requests")).longValue(),
                        number(input.get("spans")).longValue(),
                        number(input.get("loadMs")).doubleValue()),
                sections == null ? null : map(sections));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static List<Map<String, Object>> hits(Map<String, Object> response) {
        Object hits = map(response.get("hits")).get("hits");
        return hits instanceof List<?> l ? l.stream().map(ElasticAnalyticsRepository::map).toList() : List.of();
    }

    private static Number number(Object o) {
        return o instanceof Number n ? n : 0;
    }

    private static String string(Object o) {
        return o == null ? null : o.toString();
    }

    private static Instant instant(Object o) {
        try {
            return o == null ? null : Instant.parse(o.toString());
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }
}
