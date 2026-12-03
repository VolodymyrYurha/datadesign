package ch.usi.studysystem.application.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import ch.usi.studysystem.domain.analytics.AnalyticsRepository;
import org.junit.jupiter.api.Test;

class AnalyticsServiceTest {

    private final AnalyticsRepository repo = mock(AnalyticsRepository.class);
    private final AnalyticsService service = new AnalyticsService(repo);

    @Test
    void capsTheRunHistory() {
        service.runs(10_000);
        verify(repo).recent(AnalyticsService.MAX_RUNS);

        service.runs(0);
        verify(repo).recent(1);
    }

    @Test
    void blankOrOverlongIdsDoNotReachElasticsearch() {
        assertThat(service.get("  ")).isEmpty();
        assertThat(service.get("x".repeat(100))).isEmpty();
        verify(repo, never()).findById(anyString());
    }

    @Test
    void trimsTheRunId() {
        service.get("  20261203T175328Z-d99c46 ");
        verify(repo).findById("20261203T175328Z-d99c46");
    }
}
