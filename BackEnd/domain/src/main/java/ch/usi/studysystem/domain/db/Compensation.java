package ch.usi.studysystem.domain.db;

import java.util.function.Supplier;

/**
 * Marks the queries of a compensating step. A cross-store write (saga) writes MongoDB first and Neo4j second;
 * when the Neo4j step fails, the Mongo step is undone. Running the undo inside {@link #run} relabels its spans
 * as {@code compensate:<operation>}, so the query inspector shows it and Kibana finds every rolled-back write with
 * {@code operation: compensate*}.
 *
 * <p>Thread-bound like the request trace (a {@code ThreadLocal}, think {@code AsyncLocal<T>} in .NET).
 */
public final class Compensation {

    public static final String PREFIX = "compensate:";

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private Compensation() {
    }

    /** Runs {@code undo} with its spans labelled {@code compensate:<forOperation>}. */
    public static <T> T run(String forOperation, Supplier<T> undo) {
        String previous = CURRENT.get();
        CURRENT.set(forOperation);
        try {
            return undo.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    /** The label a query should be logged with: {@code operation}, or {@code compensate:<step>} inside {@link #run}. */
    public static String label(String operation) {
        String step = CURRENT.get();
        return step == null ? operation : PREFIX + step;
    }
}
