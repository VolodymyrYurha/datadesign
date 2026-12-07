package ch.usi.studysystem.domain.logs;

import java.time.Instant;
import java.util.List;

/**
 * What to look for in the request logs. Every field is optional (null = no restriction).
 *
 * @param text        trace id (prefix), route/path (contains) or text inside any raw DB query
 * @param outcomes    any of {@code success}, {@code client_error}, {@code server_error}; null or empty = all
 * @param dbs         requests that touched at least one of these ({@code neo4j}, {@code mongodb}, {@code elasticsearch}); null or empty = all
 * @param minDuration only requests that took at least this many ms
 * @param sinceMinutes only requests from the last N minutes
 * @param methods     any of the HTTP methods ({@code GET}, {@code POST}, {@code PUT}, {@code PATCH}, {@code DELETE}); null or empty = all
 * @param until       only requests up to this moment; the list pins it at its first page so new requests don't shift later pages
 */
public record LogFilter(String text, List<String> outcomes, List<String> dbs, Long minDuration, Integer sinceMinutes,
                        List<String> methods, Instant until) {

    public static LogFilter none() {
        return new LogFilter(null, null, null, null, null, null, null);
    }
}
