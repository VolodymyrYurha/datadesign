package ch.usi.studysystem.dal.elastic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.db.ElasticService;
import ch.usi.studysystem.domain.logs.LogFilter;
import ch.usi.studysystem.domain.logs.LogStats;
import ch.usi.studysystem.domain.logs.RequestLog;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Checks the request body sent to Elasticsearch and the mapping back, with ElasticService mocked. */
class ElasticLogRepositoryTest {

    private final ElasticService elastic = mock(ElasticService.class);
    private final ElasticLogRepository repo = new ElasticLogRepository(elastic);

    private static final Map<String, Object> HIT = Map.of("_source", Map.of(
            "@timestamp", "2026-12-02T14:42:07.123Z",
            "traceId", "7f3a9c1e",
            "http", Map.of("method", "GET", "route", "/api/courses/{id}", "path", "/api/courses/course:1", "status", 200),
            "durationMs", 41,
            "outcome", "success",
            "dbs", List.of("mongodb", "neo4j"),
            "spanCount", 2,
            "user", Map.of("id", "anonymous", "role", "public"),
            "spans", List.of(Map.of("spanIndex", 0, "db", "mongodb", "operation", "aggregate",
                    "query", "db.courses.aggregate([])", "durationMs", 5, "rows", 1))));

    private static Map<String, Object> searchResponse(Map<String, Object>... hits) {
        return Map.of("hits", Map.of("total", Map.of("value", 12480), "hits", List.of(hits)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void mapsHitsToRequestLogs() {
        when(elastic.search(eq("query-logs"), anyString())).thenReturn(searchResponse(HIT));

        Page<RequestLog> page = repo.search(LogFilter.none(), PageRequest.of(1, 20), SortRequest.defaults());

        assertThat(page.total()).isEqualTo(12480);
        assertThat(page.totalPages()).isEqualTo(624);
        RequestLog log = page.items().get(0);
        assertThat(log.traceId()).isEqualTo("7f3a9c1e");
        assertThat(log.route()).isEqualTo("/api/courses/{id}");
        assertThat(log.status()).isEqualTo(200);
        assertThat(log.dbs()).containsExactly("mongodb", "neo4j");
        assertThat(log.timestamp()).hasToString("2026-12-02T14:42:07.123Z");
        assertThat(log.spans().get(0).query()).isEqualTo("db.courses.aggregate([])");
    }

    @Test
    void listDoesNotLoadSpansAndSortsNewestFirstByDefault() {
        when(elastic.search(eq("query-logs"), anyString())).thenReturn(searchResponse());
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);

        repo.search(LogFilter.none(), PageRequest.of(2, 20), SortRequest.defaults());

        verify(elastic).search(eq("query-logs"), body.capture());
        assertThat(body.getValue()).contains("\"excludes\":[\"spans\",\"request.body\",\"response.body\"]", "\"from\":20", "\"size\":20")
                .containsPattern("\"@timestamp\":\\{[^}]*\"order\":\"desc\"");
    }

    @Test
    void searchTextIsEscapedAndCannotChangeTheQuery() {
        when(elastic.search(eq("query-logs"), anyString())).thenReturn(searchResponse());
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);

        repo.search(new LogFilter("a*\"} ], \"script\": \"x", null, null, null, null, null, null),
                PageRequest.of(1, 20), SortRequest.defaults());

        verify(elastic).search(eq("query-logs"), body.capture());
        assertThat(body.getValue()).doesNotContain("\"script\": \"x").contains("\\\\*").contains("\\\"script\\\"");
    }

    @Test
    void searchTextIsFuzzyOverBodiesAndQueryString() {
        String q = ElasticLogRepository.textClause("MarcoS").toString();

        assertThat(q).contains("response.body=", "query=MarcoS", "fuzziness=AUTO")
                .contains("request.body=", "http.query=", "spans.query.keyword=");
    }

    @Test
    void filtersBecomeFilterClauses() {
        Map<String, Object> q = ElasticLogRepository.query(new LogFilter(null, List.of("server_error", "client_error"), List.of("neo4j", "mongodb"), 100L, 24 * 60, List.of("POST"), null));

        assertThat(q.toString()).contains("terms", "outcome=[server_error, client_error]", "dbs=[neo4j, mongodb]", "gte=100", "gte=now-1440m", "http.method=[POST]");
    }

    @Test
    void pagingStopsAtTheElasticsearchWindow() {
        when(elastic.search(eq("query-logs"), anyString())).thenReturn(searchResponse());
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);

        repo.search(LogFilter.none(), PageRequest.of(100, 100), SortRequest.defaults());

        verify(elastic).search(eq("query-logs"), body.capture());
        assertThat(body.getValue()).contains("\"from\":9900");
    }

    @Test
    void unknownSortFieldFallsBackToTime() {
        assertThat(ElasticLogRepository.sortClause(SortRequest.of("bogus", "asc")).get(0).toString()).contains("@timestamp");
        assertThat(ElasticLogRepository.sortClause(SortRequest.of("duration", "desc")).get(0).toString()).contains("durationMs");
    }

    @Test
    void statsReadAggregations() {
        when(elastic.search(eq("query-logs"), anyString())).thenReturn(Map.of(
                "hits", Map.of("total", Map.of("value", 200), "hits", List.of()),
                "aggregations", Map.of(
                        "p95", Map.of("values", Map.of("95.0", 84.0)),
                        "errors", Map.of("doc_count", 4),
                        "dbCalls", Map.of("value", 310.0),
                        "slowest", Map.of("value", 612.0),
                        "perBucket", Map.of("buckets", List.of(
                                Map.of("key", 1796223600000L, "doc_count", 90, "client", Map.of("doc_count", 3), "server", Map.of("doc_count", 1)))))));

        LogStats stats = repo.stats(new LogFilter(null, null, null, null, 24 * 60, null, null));

        assertThat(stats.requests()).isEqualTo(200);
        assertThat(stats.errorRate()).isEqualTo(0.02);
        assertThat(stats.p95Ms()).isEqualTo(84.0);
        assertThat(stats.dbCalls()).isEqualTo(310);
        assertThat(stats.slowestMs()).isEqualTo(612);
        assertThat(stats.bucketMinutes()).isEqualTo(60);
        assertThat(stats.buckets()).hasSize(1);
        assertThat(stats.buckets().get(0).clientErrors()).isEqualTo(3);
        assertThat(stats.buckets().get(0).serverErrors()).isEqualTo(1);
    }

    @Test
    void untilPinsBothEndsOfTheRange() {
        Map<String, Object> q = ElasticLogRepository.query(
                new LogFilter(null, null, null, null, 30, null, java.time.Instant.parse("2026-12-06T16:00:00Z")));

        assertThat(q.toString()).contains("lte=2026-12-06T16:00:00Z", "gte=2026-12-06T16:00:00Z||-30m").doesNotContain("now");
    }
}
