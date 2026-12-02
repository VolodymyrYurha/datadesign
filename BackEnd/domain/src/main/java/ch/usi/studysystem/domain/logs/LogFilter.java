package ch.usi.studysystem.domain.logs;

import java.util.List;

/**
 * What to look for in the request logs. Every field is optional (null = no restriction).
 *
 * @param text        trace id (prefix), route/path (contains) or text inside any raw DB query
 * @param outcomes    any of {@code success}, {@code client_error}, {@code server_error}; null or empty = all
 * @param dbs         requests that touched at least one of these ({@code neo4j}, {@code mongodb}, {@code elasticsearch}); null or empty = all
 * @param minDuration only requests that took at least this many ms
 * @param sinceHours  only requests from the last N hours
 */
public record LogFilter(String text, List<String> outcomes, List<String> dbs, Long minDuration, Integer sinceHours) {

    public static LogFilter none() {
        return new LogFilter(null, null, null, null, null);
    }
}
