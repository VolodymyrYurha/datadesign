package ch.usi.studysystem.domain.db;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Direct access to MongoDB with queries written as JSON (the same syntax as mongosh), e.g.
 * {@code find("courses", "{ \"credits\": { \"$gte\": 6 } }")}.
 * Documents come back as maps; ObjectIds and dates are converted to strings.
 *
 * <p>The write methods take an {@code operation} name, e.g. {@code enrolCourse}. It becomes the span's
 * {@code operation} in the query inspector and in the {@code query-spans} logs, so the steps of a write can be
 * told apart (and found again in Kibana).
 */
public interface MongoService {

    List<Map<String, Object>> find(String collection, String filterJson);

    /** {@code pipelineJson} is a JSON array of stages, e.g. {@code [{ "$group": { ... } }]}. */
    List<Map<String, Object>> aggregate(String collection, String pipelineJson);

    long count(String collection, String filterJson);

    /** Runs a database command, e.g. {@code { "buildInfo": 1 }}. */
    Map<String, Object> runCommand(String commandJson);

    // ---------- writes ----------

    /** {@code db.<collection>.insertOne(<document>)}. A unique index violation throws {@link DuplicateKeyException}. */
    void insertOne(String operation, String collection, String documentJson);

    /**
     * {@code db.<collection>.updateOne(<filter>, <update>, { arrayFilters: [...] })}.
     *
     * @param arrayFiltersJson a JSON array for the {@code $[name]} placeholders in the update, or null
     */
    WriteResult updateOne(String operation, String collection, String filterJson, String updateJson,
                          String arrayFiltersJson);

    /**
     * {@code db.<collection>.findOneAndUpdate(<filter>, <update>, { upsert, returnDocument: "after" })}:
     * atomic read-modify-write, e.g. a {@code $inc} counter.
     */
    Optional<Map<String, Object>> findOneAndUpdate(String operation, String collection, String filterJson,
                                                   String updateJson, boolean upsert);

    /** {@code db.<collection>.findOneAndDelete(<filter>)}: deletes and returns the deleted document. */
    Optional<Map<String, Object>> findOneAndDelete(String operation, String collection, String filterJson);

    /**
     * What an update did.
     *
     * @param matched  documents the filter matched (0 = not found, or a guard in the filter failed)
     * @param modified documents actually changed
     */
    record WriteResult(long matched, long modified) {
        public boolean found() {
            return matched > 0;
        }
    }
}
