package ch.usi.studysystem.application.common;

/**
 * The second store of a cross-store write (Neo4j) failed.
 * <ul>
 *   <li>{@link #compensated()} true: the first step (MongoDB) was undone, both stores are as before. The API answers
 *       503 {@code CROSS_STORE_ROLLED_BACK}; the client can retry.</li>
 *   <li>false: the undo failed too, so the stores disagree until the consistency check repairs them. The API
 *       answers 500 {@code CROSS_STORE_INCONSISTENT}.</li>
 * </ul>
 */
public class CrossStoreWriteException extends RuntimeException {

    private final String operation;
    private final boolean compensated;

    public CrossStoreWriteException(String operation, Throwable cause, boolean compensated) {
        super(message(operation, cause, compensated), cause);
        this.operation = operation;
        this.compensated = compensated;
    }

    public String operation() {
        return operation;
    }

    public boolean compensated() {
        return compensated;
    }

    public String code() {
        return compensated ? "CROSS_STORE_ROLLED_BACK" : "CROSS_STORE_INCONSISTENT";
    }

    private static String message(String operation, Throwable cause, boolean compensated) {
        String why = cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
        return compensated
                ? "Neo4j step of " + operation + " failed (" + why + "); the MongoDB change was rolled back. Retry later."
                : "Neo4j step of " + operation + " failed (" + why + ") and rolling back MongoDB failed too; "
                        + "the stores disagree until they are reconciled.";
    }
}
