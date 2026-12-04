package ch.usi.studysystem.domain.logs;

import java.time.Instant;
import java.util.Map;

/**
 * One database call inside a logged request: the raw query as it was sent, with timing and result size.
 * Read from the nested {@code spans} of a {@code query-logs} document.
 *
 * @param db   {@code neo4j}, {@code mongodb} or {@code elasticsearch}
 * @param rows result size, null when not applicable
 * @param error failure message, null on success
 */
public record LogSpan(
        int spanIndex,
        String db,
        String operation,
        String language,
        String query,
        Map<String, Object> params,
        long durationMs,
        Integer rows,
        String error,
        Instant startedAt) {
}
