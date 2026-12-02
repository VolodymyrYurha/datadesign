package ch.usi.studysystem.domain.logs;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import java.util.Optional;

/**
 * Where the request logs are read from (an {@code IRequestLogRepository} in .NET).
 * {@code dal/elastic/ElasticLogRepository} implements it on Elasticsearch.
 */
public interface LogRepository {

    /**
     * Requests matching the filter, one page at a time, without their DB calls.
     * Sort fields: {@code time} (default, newest first), {@code duration}, {@code status}, {@code request}.
     */
    Page<RequestLog> search(LogFilter filter, PageRequest page, SortRequest sort);

    /** One request with all its DB calls (raw queries, params, timings). */
    Optional<RequestLog> findByTraceId(String traceId);

    /** Aggregations (count, p95, errors, histogram) over the same filter as {@link #search}. */
    LogStats stats(LogFilter filter);
}
