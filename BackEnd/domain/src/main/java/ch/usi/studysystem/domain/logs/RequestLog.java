package ch.usi.studysystem.domain.logs;

import java.time.Instant;
import java.util.List;

/**
 * One HTTP request the backend handled, as stored in the {@code query-logs} data stream of Elasticsearch.
 * Like a row of a request log table in .NET, plus the DB calls the request made.
 *
 * @param outcome {@code success} (status below 400), {@code client_error} or {@code server_error}
 * @param route   route template such as {@code /api/courses/{id}}; null if no controller matched
 * @param dbs     distinct databases touched, e.g. {@code ["mongodb","neo4j"]}
 * @param requestBody  JSON request body, cut at 16 KB by default; null in list results and when there was none
 * @param responseBody JSON response body, same rules
 * @param spans   the DB calls; empty in list results (only the detail view loads them)
 */
public record RequestLog(
        String traceId,
        Instant timestamp,
        String method,
        String path,
        String route,
        String query,
        int status,
        long durationMs,
        String outcome,
        List<String> dbs,
        int spanCount,
        long dbDurationMs,
        String userId,
        String userRole,
        String errorType,
        String errorMessage,
        String appVersion,
        String requestBody,
        String responseBody,
        List<LogSpan> spans) {
}
