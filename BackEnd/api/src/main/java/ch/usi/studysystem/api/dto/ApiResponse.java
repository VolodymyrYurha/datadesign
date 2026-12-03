package ch.usi.studysystem.api.dto;

import ch.usi.studysystem.infrastructure.tracing.QuerySpan;
import ch.usi.studysystem.infrastructure.tracing.TraceContext;
import java.util.List;

/**
 * Envelope for every API response. {@code meta} carries the trace id and the DB
 * spans, which is what the frontend query inspector renders.
 */
public record ApiResponse<T>(T data, Meta meta, ApiError error) {

    public record Meta(String traceId, long durationMs, List<QuerySpan> queries) {
    }

    /** {@code details} carries extra data for some errors (e.g. the missing prerequisites), else null. */
    public record ApiError(String code, String message, Object details) {
        public ApiError(String code, String message) {
            this(code, message, null);
        }
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(data, currentMeta(), null);
    }

    public static <T> ApiResponse<T> fail(String code, String message) {
        return fail(code, message, null);
    }

    public static <T> ApiResponse<T> fail(String code, String message, Object details) {
        return new ApiResponse<>(null, currentMeta(), new ApiError(code, message, details));
    }

    private static Meta currentMeta() {
        TraceContext ctx = TraceContext.current();
        if (ctx == null) {
            return new Meta(null, 0, List.of());
        }
        return new Meta(ctx.traceId(), ctx.elapsedMs(), ctx.spans());
    }
}
