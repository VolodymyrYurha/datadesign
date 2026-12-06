package ch.usi.studysystem.application.logs;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.logs.LogFilter;
import ch.usi.studysystem.domain.logs.LogRepository;
import ch.usi.studysystem.domain.logs.LogStats;
import ch.usi.studysystem.domain.logs.RequestLog;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Use cases around the query logs. Cleans up the filter coming from the URL (known values only, capped
 * lengths) before it reaches the repository, so the repository only sees valid input.
 */
@Service
public class LogService {

    static final int MAX_TEXT_LENGTH = 200;
    static final int MAX_MINUTES = 365 * 24 * 60;
    static final Set<String> OUTCOMES = Set.of("success", "client_error", "server_error");
    static final Set<String> DBS = Set.of("neo4j", "mongodb", "elasticsearch");
    static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private final LogRepository logs;

    public LogService(LogRepository logs) {
        this.logs = logs;
    }

    public Page<RequestLog> list(LogFilter filter, PageRequest page, SortRequest sort) {
        return logs.search(clean(filter), page, sort);
    }

    public LogStats stats(LogFilter filter) {
        return logs.stats(clean(filter));
    }

    public Optional<RequestLog> get(String traceId) {
        return logs.findByTraceId(traceId == null ? "" : traceId.strip());
    }

    /** Keeps the known values, once each; null when none is left (= no restriction). */
    private static List<String> only(List<String> values, Set<String> allowed) {
        if (values == null) {
            return null;
        }
        List<String> kept = values.stream().map(String::strip).filter(allowed::contains).distinct().toList();
        return kept.isEmpty() ? null : kept;
    }

    static LogFilter clean(LogFilter f) {
        String text = f.text() == null ? null : f.text().strip();
        if (text != null && text.length() > MAX_TEXT_LENGTH) {
            text = text.substring(0, MAX_TEXT_LENGTH);
        }
        return new LogFilter(
                text == null || text.isEmpty() ? null : text,
                only(f.outcomes(), OUTCOMES),
                only(f.dbs(), DBS),
                f.minDuration() != null && f.minDuration() > 0 ? f.minDuration() : null,
                f.sinceMinutes() != null && f.sinceMinutes() > 0 ? Math.min(f.sinceMinutes(), MAX_MINUTES) : null,
                only(f.methods() == null ? null : f.methods().stream().map(m -> m.toUpperCase(Locale.ROOT)).toList(), METHODS),
                f.until());
    }
}
