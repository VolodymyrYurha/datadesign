package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.api.error.NotFoundException;
import ch.usi.studysystem.application.logs.LogService;
import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.logs.LogFilter;
import ch.usi.studysystem.domain.logs.LogStats;
import ch.usi.studysystem.domain.logs.RequestLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logs")
@Tag(name = "Logs", description = "Query logs: every request and every DB call the backend made (Elasticsearch)")
public class LogController {

    private final LogService logs;

    public LogController(LogService logs) {
        this.logs = logs;
    }

    @GetMapping
    @Operation(summary = "List logged requests (paged)",
            description = "Newest first unless `sort` says otherwise. `q` matches a trace id (prefix), a route/path, "
                    + "or text inside any raw DB query of the request. Returns one page: `items`, `page`, `size`, `total`, `totalPages`. "
                    + "Elasticsearch only pages through the first 10,000 hits; narrow the filter to go further back.")
    public ApiResponse<Page<RequestLog>> list(
            @Parameter(description = "Trace id prefix, route or path fragment, or text in a DB query")
            @RequestParam(required = false) String q,
            @Parameter(description = "One or more of success, client_error, server_error (comma separated or repeated)")
            @RequestParam(required = false) List<String> outcome,
            @Parameter(description = "One or more of neo4j, mongodb, elasticsearch: requests that used any of them")
            @RequestParam(required = false) List<String> db,
            @Parameter(description = "Minimum request duration in ms")
            @RequestParam(required = false) Long minDuration,
            @Parameter(description = "Only the last N minutes (the UI sends minutes, hours or days converted to minutes)")
            @RequestParam(required = false) Integer sinceMinutes,
            @Parameter(description = "Only the last N hours (older form of sinceMinutes, used when sinceMinutes is not given)")
            @RequestParam(required = false) Integer sinceHours,
            @Parameter(description = "One or more HTTP methods: GET, POST, PUT, PATCH, DELETE")
            @RequestParam(required = false) List<String> method,
            @Parameter(description = "Only requests up to this ISO instant, e.g. 2026-12-06T16:00:00Z. Send the same value for every page so new requests don't shift the pages.")
            @RequestParam(required = false) String until,
            @Parameter(description = "1-based page number")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_PAGE) int page,
            @Parameter(description = "Items per page (1-100)")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE) int size,
            @Parameter(description = "Sort field: time, duration, status or request")
            @RequestParam(defaultValue = "time") String sort,
            @Parameter(description = "asc or desc")
            @RequestParam(defaultValue = "desc") String order) {
        LogFilter filter = new LogFilter(q, outcome, db, minDuration, minutes(sinceMinutes, sinceHours), method, instant(until));
        return ApiResponse.ok(logs.list(filter, new PageRequest(page, size), SortRequest.of(sort, order)));
    }

    @GetMapping("/stats")
    @Operation(summary = "Request statistics and histogram",
            description = "Count, p95 latency, error rate, DB calls, slowest request and requests per time bucket, "
                    + "for the same filters as the list.")
    public ApiResponse<LogStats> stats(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<String> outcome,
            @RequestParam(required = false) List<String> db,
            @RequestParam(required = false) Long minDuration,
            @RequestParam(required = false) Integer sinceMinutes,
            @RequestParam(required = false) Integer sinceHours,
            @RequestParam(required = false) List<String> method) {
        return ApiResponse.ok(logs.stats(new LogFilter(q, outcome, db, minDuration, minutes(sinceMinutes, sinceHours), method, null)));
    }

    @GetMapping("/{traceId}")
    @Operation(summary = "One logged request with its DB calls", description = "The trace id is also the X-Trace-Id response header.")
    public ApiResponse<RequestLog> get(@PathVariable String traceId) {
        return ApiResponse.ok(logs.get(traceId)
                .orElseThrow(() -> new NotFoundException("No logged request with trace id " + traceId)));
    }

    /** null when missing or not an ISO instant (then the list simply runs up to now). */
    private static java.time.Instant instant(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return java.time.Instant.parse(value.strip());
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    /** sinceMinutes wins; sinceHours is still accepted so old links keep working. */
    private static Integer minutes(Integer sinceMinutes, Integer sinceHours) {
        if (sinceMinutes != null) return sinceMinutes;
        return sinceHours == null ? null : (int) Math.min((long) sinceHours * 60, Integer.MAX_VALUE);
    }
}
