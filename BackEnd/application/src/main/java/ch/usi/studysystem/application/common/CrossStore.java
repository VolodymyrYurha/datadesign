package ch.usi.studysystem.application.common;

import ch.usi.studysystem.domain.db.Compensation;
import java.util.function.BooleanSupplier;

/**
 * The saga used by every admin write: MongoDB (source of truth) is written first, then Neo4j. MongoDB and Neo4j
 * share no transaction (there is no {@code TransactionScope} spanning both), so when the Neo4j step fails the Mongo
 * step is undone by a compensating write. Both steps are idempotent, so a retry after a 503 is safe.
 *
 * <pre>{@code
 * mongo.addCourse(...);                                    // step 1
 * CrossStore.graphStep("enrolCourse",
 *         () -> graph.addTook(...),                        // step 2
 *         () -> mongo.removeCourse(...));                  // undo of step 1, logged as compensate:enrolCourse
 * }</pre>
 */
public final class CrossStore {

    private CrossStore() {
    }

    /**
     * Runs the Neo4j step. If it throws, or returns false (a node it needs is missing, i.e. the stores drifted),
     * runs {@code undoMongo} with its queries labelled {@code compensate:<operation>} and throws
     * {@link CrossStoreWriteException}.
     */
    public static void graphStep(String operation, BooleanSupplier graphWrite, Runnable undoMongo) {
        RuntimeException failure;
        try {
            if (graphWrite.getAsBoolean()) {
                return;
            }
            failure = new IllegalStateException("Neo4j has no matching node, the stores are out of sync");
        } catch (RuntimeException e) {
            failure = e;
        }
        try {
            Compensation.run(operation, () -> {
                undoMongo.run();
                return null;
            });
        } catch (RuntimeException undoFailed) {
            failure.addSuppressed(undoFailed);
            throw new CrossStoreWriteException(operation, failure, false);
        }
        throw new CrossStoreWriteException(operation, failure, true);
    }
}
