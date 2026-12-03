package ch.usi.studysystem.domain.analytics;

import java.util.List;
import java.util.Optional;

/**
 * Where the Spark job's results are read from ({@code IAnalyticsRepository} in .NET).
 * {@code dal/elastic/ElasticAnalyticsRepository} implements it on the {@code spark-analytics} index.
 */
public interface AnalyticsRepository {

    /** The newest run, with its sections. Empty before the Spark job has run once. */
    Optional<AnalyticsRun> latest();

    /** One run with its sections. */
    Optional<AnalyticsRun> findById(String runId);

    /** The newest runs first, without their sections. */
    List<AnalyticsRun> recent(int limit);
}
