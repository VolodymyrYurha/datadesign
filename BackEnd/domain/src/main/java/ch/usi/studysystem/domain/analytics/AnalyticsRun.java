package ch.usi.studysystem.domain.analytics;

import java.time.Instant;
import java.util.Map;

/**
 * One run of the Spark job over the query logs ({@code DataPipeline/spark/query_log_analytics.py}), as stored in the
 * {@code spark-analytics} index.
 *
 * <p>The run's own fields are typed. The {@code sections} (overview, databases, endpoints, slowQueries,
 * repeatedQueries, readsVsWrites, statusCodes, errors, writeSaga, timeline, rddVsDataFrame, formats) are passed through as the Spark job wrote them: each one has
 * the Spark SQL / PySpark {@code code} that produced it, its {@code ms} and its {@code rows}. The Python job owns
 * that shape, so the backend does not duplicate it (like returning a {@code JsonElement} in .NET).
 *
 * @param durationMs whole Spark run, from session start to result written
 * @param master     Spark master URL, {@code local[*]} = one JVM using all CPU cores
 * @param source     the index the job read, {@code query-logs}
 * @param sections   null in run lists, filled when one run is read
 */
public record AnalyticsRun(
        String runId,
        Instant timestamp,
        long durationMs,
        String sparkVersion,
        String master,
        String source,
        Input input,
        Map<String, Object> sections) {

    /**
     * @param requests HTTP requests (query-logs documents) the run read
     * @param spans    DB calls in them (the nested {@code spans}, one row each after {@code explode})
     * @param loadMs   time to read and cache both tables from Elasticsearch
     */
    public record Input(long requests, long spans, double loadMs) {
    }
}
