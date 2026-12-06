package ch.usi.studysystem.api.tracing;

import ch.usi.studysystem.infrastructure.tracing.RequestTrace;
import ch.usi.studysystem.infrastructure.tracing.TraceContext;
import ch.usi.studysystem.infrastructure.tracing.TraceSink;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Assigns a trace id to every HTTP request, returns it as {@code X-Trace-Id},
 * and hands the finished trace to every {@link TraceSink} (log, Elasticsearch).
 *
 * <p>It also keeps a copy of the JSON request and response body (like request/response logging middleware
 * in ASP.NET Core), cut at {@code app.query-logs.max-body-bytes}. Bodies of the login endpoint are never stored,
 * and the responses of {@code /api/logs} and {@code /api/analytics} are skipped, otherwise the log would store itself
 * (and the Spark results computed from it).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Trace-Id";

    private static final Logger log = LoggerFactory.getLogger(TraceIdFilter.class);

    private final List<TraceSink> sinks;
    private final int maxBodyBytes;

    public TraceIdFilter(List<TraceSink> sinks, @Value("${app.query-logs.max-body-bytes:16384}") int maxBodyBytes) {
        this.sinks = List.copyOf(sinks);
        this.maxBodyBytes = Math.max(0, maxBodyBytes);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest rawRequest, HttpServletResponse rawResponse, FilterChain chain)
            throws ServletException, IOException {
        boolean keepBodies = maxBodyBytes > 0;
        ContentCachingRequestWrapper request = keepBodies ? new ContentCachingRequestWrapper(rawRequest, maxBodyBytes) : null;
        ContentCachingResponseWrapper response = keepBodies ? new ContentCachingResponseWrapper(rawResponse) : null;
        HttpServletRequest req = keepBodies ? request : rawRequest;
        HttpServletResponse res = keepBodies ? response : rawResponse;

        String incoming = req.getHeader(HEADER);
        String traceId = (incoming != null && !incoming.isBlank()) ? incoming : UUID.randomUUID().toString();

        TraceContext ctx = TraceContext.start(traceId);
        MDC.put("traceId", traceId);
        res.setHeader(HEADER, traceId);
        try {
            chain.doFilter(req, res);
        } catch (IOException | ServletException | RuntimeException e) {
            TraceContext.recordError(e);
            throw e;
        } finally {
            try {
                publish(toTrace(ctx, req, res, bodyOf(request, rawRequest), bodyOf(response, rawRequest)));
                if (response != null) {
                    response.copyBodyToResponse(); // the wrapper held the body back; send it now
                }
            } finally {
                MDC.remove("traceId");
                TraceContext.clear();
            }
        }
    }

    private static RequestTrace toTrace(TraceContext ctx, HttpServletRequest request, HttpServletResponse response,
                                        String requestBody, String responseBody) {
        Throwable error = ctx.error();
        Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        int status = response.getStatus();
        if (error != null && status < 400) {
            status = 500; // the exception escaped the filter chain; the container turns it into a 500
        }
        return new RequestTrace(
                ctx.traceId(),
                ctx.startedAt(),
                request.getMethod(),
                request.getRequestURI(),
                route != null ? route.toString() : null,
                request.getQueryString(),
                status,
                ctx.elapsedMs(),
                error != null ? error.getClass().getName() : null,
                error != null ? error.getMessage() : null,
                ctx.userId(),
                ctx.userRole(),
                request.getRemoteAddr(),
                request.getHeader("User-Agent"),
                requestBody,
                responseBody,
                ctx.spans());
    }

    /** The request body as text, or null if there is none, it is not JSON, or it must not be stored. */
    private String bodyOf(ContentCachingRequestWrapper request, HttpServletRequest raw) {
        if (request == null || isSensitive(raw) || !isJson(raw.getContentType())) {
            return null;
        }
        return asText(request.getContentAsByteArray(), request.getContentLength());
    }

    /** Pages that show the logs themselves (Logs, Analytics). */
    private static boolean isLogView(HttpServletRequest raw) {
        String uri = raw.getRequestURI();
        return uri.startsWith("/api/logs") || uri.startsWith("/api/analytics");
    }

    private String bodyOf(ContentCachingResponseWrapper response, HttpServletRequest raw) {
        if (response == null || isLogView(raw) || isSensitive(raw) || !isJson(response.getContentType())) {
            return null;
        }
        return asText(response.getContentAsByteArray(), response.getContentSize());
    }

    /** Login bodies hold the admin password; they are never stored. */
    private static boolean isSensitive(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/auth");
    }

    private static boolean isJson(String contentType) {
        return contentType != null && contentType.toLowerCase().contains("json");
    }

    private String asText(byte[] bytes, long fullLength) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        int keep = Math.min(bytes.length, maxBodyBytes);
        String text = new String(bytes, 0, keep, StandardCharsets.UTF_8);
        return fullLength > keep ? text + "… [cut at " + keep + " of " + fullLength + " bytes]" : text;
    }

    private void publish(RequestTrace trace) {
        for (TraceSink sink : sinks) {
            try {
                sink.record(trace);
            } catch (RuntimeException e) {
                log.warn("Trace sink {} failed", sink.getClass().getSimpleName(), e); // never break the response
            }
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        // Docs and static assets are not interesting for the query log.
        return path.startsWith("/scalar") || path.startsWith("/v3/api-docs");
    }
}
