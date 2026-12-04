package ch.usi.studysystem.domain.db;

/** A write broke a unique index (Mongo error 11000), like a SQL unique constraint violation. */
public class DuplicateKeyException extends RuntimeException {

    public DuplicateKeyException(String message, Throwable cause) {
        super(message, cause);
    }

    /** True when the violated index is on {@code field}, e.g. "matriculationNumber". */
    public boolean isOn(String field) {
        return getMessage() != null && getMessage().contains(field);
    }
}
