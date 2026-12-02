package ch.usi.studysystem.domain.logs;

import java.time.Instant;
import java.util.List;

/**
 * Numbers for the "Requests over time" card, computed by Elasticsearch aggregations over the same filter as the list.
 *
 * @param p95Ms       95th percentile of the request duration ({@code percentiles} aggregation)
 * @param errorRate   share of requests with status 400 or above, 0..1
 * @param dbCalls     sum of the DB calls of all matching requests
 * @param slowestMs   longest request
 * @param bucketMinutes width of one histogram bar
 * @param buckets     requests per time bucket ({@code date_histogram}), oldest first
 */
public record LogStats(
        long requests,
        double p95Ms,
        double errorRate,
        long dbCalls,
        long slowestMs,
        int bucketMinutes,
        List<Bucket> buckets) {

    /**
     * @param count        all requests in the bucket
     * @param clientErrors how many of them ended with a 4xx status
     * @param serverErrors how many of them ended with a 5xx status (the rest of {@code count} succeeded)
     */
    public record Bucket(Instant start, long count, long clientErrors, long serverErrors) {
    }
}
