package ch.usi.studysystem.dal.elastic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.analytics.AnalyticsRun;
import ch.usi.studysystem.domain.db.ElasticService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Checks the request body sent to Elasticsearch and the mapping back, with ElasticService mocked. */
class ElasticAnalyticsRepositoryTest {

    private final ElasticService elastic = mock(ElasticService.class);
    private final ElasticAnalyticsRepository repo = new ElasticAnalyticsRepository(elastic);

    private static final Map<String, Object> HIT = Map.of("_source", Map.of(
            "runId", "20261203T175328Z-d99c46",
            "@timestamp", "2026-12-03T17:53:28.556003Z",
            "durationMs", 12578,
            "sparkVersion", "3.5.9",
            "master", "local[*]",
            "source", "query-logs",
            "input", Map.of("requests", 469, "spans", 1074, "loadMs", 3103.4),
            "sections", Map.of("databases", Map.of(
                    "code", "SELECT db, count(*) AS calls FROM spans GROUP BY db",
                    "rows", List.of(Map.of("db", "neo4j", "calls", 430))))));

    private static Map<String, Object> response(Map<String, Object>... hits) {
        return Map.of("hits", Map.of("hits", List.of(hits)));
    }

    @Test
    void latestIsTheNewestRunWithItsSections() {
        when(elastic.search(eq("spark-analytics"), anyString())).thenReturn(response(HIT));

        AnalyticsRun run = repo.latest().orElseThrow();

        assertThat(run.runId()).isEqualTo("20261203T175328Z-d99c46");
        assertThat(run.timestamp()).hasToString("2026-12-03T17:53:28.556003Z");
        assertThat(run.input().requests()).isEqualTo(469);
        assertThat(run.input().spans()).isEqualTo(1074);
        assertThat(run.sections()).containsKey("databases");

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(elastic).search(eq("spark-analytics"), body.capture());
        assertThat(body.getValue()).contains("\"sort\":[{\"@timestamp\"").contains("\"order\":\"desc\"").contains("\"size\":1");
    }

    @Test
    void emptyBeforeTheFirstRun() {
        when(elastic.search(eq("spark-analytics"), anyString())).thenReturn(response());

        assertThat(repo.latest()).isEqualTo(Optional.empty());
    }

    @Test
    void historyLeavesTheSectionsOut() {
        when(elastic.search(eq("spark-analytics"), anyString())).thenReturn(response(HIT));

        repo.recent(20);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(elastic).search(eq("spark-analytics"), body.capture());
        assertThat(body.getValue()).contains("\"excludes\":[\"sections\"]").contains("\"size\":20");
    }

    @Test
    void runIdIsATermValueNotQuerySyntax() {
        when(elastic.search(eq("spark-analytics"), anyString())).thenReturn(response());

        repo.findById("x\" OR *");

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(elastic).search(eq("spark-analytics"), body.capture());
        assertThat(body.getValue()).contains("{\"term\":{\"runId\":\"x\\\" OR *\"}}");
    }
}
