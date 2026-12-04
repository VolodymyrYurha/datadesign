package ch.usi.studysystem.dal.mongo;

import ch.usi.studysystem.domain.common.SequenceGenerator;
import ch.usi.studysystem.domain.db.MongoService;
import java.util.Map;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link SequenceGenerator} on a {@code counters} collection: one document per counter,
 * {@code { _id: "student", seq: 1043 }}. {@code findOneAndUpdate} with {@code $inc} and {@code upsert} is atomic,
 * so two parallel requests never get the same number (MongoDB's answer to a SQL {@code IDENTITY}).
 */
@Repository
public class MongoSequenceGenerator implements SequenceGenerator {

    static final String COLLECTION = "counters";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final MongoService mongo;

    public MongoSequenceGenerator(MongoService mongo) {
        this.mongo = mongo;
    }

    @Override
    public long next(String counter) {
        Map<String, Object> doc = mongo.findOneAndUpdate("nextSequence", COLLECTION,
                        "{ \"_id\": %s }".formatted(JSON.writeValueAsString(counter)),
                        "{ \"$inc\": { \"seq\": 1 } }", true)
                .orElseThrow(() -> new IllegalStateException("Counter " + counter + " was not created"));
        return ((Number) doc.get("seq")).longValue();
    }

    @Override
    public void raiseTo(String counter, long value) {
        // $max only ever moves the counter up, so this is safe to run at any time.
        mongo.findOneAndUpdate("raiseSequence", COLLECTION,
                "{ \"_id\": %s }".formatted(JSON.writeValueAsString(counter)),
                "{ \"$max\": { \"seq\": %d } }".formatted(value), true);
    }
}
