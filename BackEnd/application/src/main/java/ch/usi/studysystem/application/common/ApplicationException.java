package ch.usi.studysystem.application.common;

/**
 * Base of the errors a use case reports on purpose (bad input, conflict, missing record). The API turns each
 * subclass into its HTTP status and the {@code code} into {@code error.code} of the response, like mapping
 * exceptions to {@code ProblemDetails} in ASP.NET.
 */
public abstract class ApplicationException extends RuntimeException {

    private final String code;
    private final transient Object details;

    protected ApplicationException(String code, String message, Object details, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.details = details;
    }

    /** Machine-readable reason, e.g. {@code PREREQUISITES_MISSING}. */
    public String code() {
        return code;
    }

    /** Extra data for the client (e.g. the missing prerequisites), or null. */
    public Object details() {
        return details;
    }

    /** 404: the record the request names does not exist. */
    public static class NotFound extends ApplicationException {
        public NotFound(String message) {
            super("NOT_FOUND", message, null, null);
        }
    }

    /** 400: the request breaks a rule that needs no database to check (format, range, immutable field). */
    public static class Invalid extends ApplicationException {
        public Invalid(String code, String message) {
            super(code, message, null, null);
        }
    }

    /** 409: the request is well-formed but the current state does not allow it. */
    public static class Conflict extends ApplicationException {
        public Conflict(String code, String message) {
            this(code, message, null);
        }

        public Conflict(String code, String message, Object details) {
            super(code, message, details, null);
        }
    }
}
