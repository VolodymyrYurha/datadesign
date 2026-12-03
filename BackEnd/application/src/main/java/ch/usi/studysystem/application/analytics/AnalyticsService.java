package ch.usi.studysystem.application.analytics;

import ch.usi.studysystem.domain.analytics.AnalyticsRepository;
import ch.usi.studysystem.domain.analytics.AnalyticsRun;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Use cases around the Spark analytics: the latest run, one run, the run history. */
@Service
public class AnalyticsService {

    static final int MAX_RUNS = 50;
    static final int MAX_ID_LENGTH = 64;

    private final AnalyticsRepository analytics;

    public AnalyticsService(AnalyticsRepository analytics) {
        this.analytics = analytics;
    }

    public Optional<AnalyticsRun> latest() {
        return analytics.latest();
    }

    public Optional<AnalyticsRun> get(String runId) {
        String id = runId == null ? "" : runId.strip();
        return id.isEmpty() || id.length() > MAX_ID_LENGTH ? Optional.empty() : analytics.findById(id);
    }

    public List<AnalyticsRun> runs(int limit) {
        return analytics.recent(Math.clamp(limit, 1, MAX_RUNS));
    }
}
