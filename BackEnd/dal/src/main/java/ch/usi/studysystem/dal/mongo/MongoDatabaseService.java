package ch.usi.studysystem.dal.mongo;

import ch.usi.studysystem.dal.common.DatabaseService;
import ch.usi.studysystem.domain.DataStore;
import ch.usi.studysystem.domain.db.DuplicateKeyException;
import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.infrastructure.tracing.QueryTracer;
import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.result.UpdateResult;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

@Service
public class MongoDatabaseService extends DatabaseService implements MongoService {

    private final MongoTemplate mongo;

    public MongoDatabaseService(MongoTemplate mongo, QueryTracer tracer) {
        super(tracer);
        this.mongo = mongo;
    }

    @Override
    protected DataStore store() {
        return DataStore.mongodb;
    }

    @Override
    public List<Map<String, Object>> find(String collection, String filterJson) {
        String shown = "db." + collection + ".find(" + filterJson + ")";
        return execute("find", shown, Map.of(), () -> {
            List<Map<String, Object>> out = new ArrayList<>();
            mongo.getCollection(collection).find(Document.parse(filterJson)).forEach(d -> out.add(toMap(d)));
            return out;
        });
    }

    @Override
    public List<Map<String, Object>> aggregate(String collection, String pipelineJson) {
        String shown = "db." + collection + ".aggregate(" + pipelineJson + ")";
        return execute("aggregate", shown, Map.of(), () -> {
            List<Document> pipeline = Document.parse("{\"p\": " + pipelineJson + "}").getList("p", Document.class);
            List<Map<String, Object>> out = new ArrayList<>();
            mongo.getCollection(collection).aggregate(pipeline).forEach(d -> out.add(toMap(d)));
            return out;
        });
    }

    @Override
    public long count(String collection, String filterJson) {
        String shown = "db." + collection + ".countDocuments(" + filterJson + ")";
        return execute("count", shown, Map.of(),
                () -> mongo.getCollection(collection).countDocuments(Document.parse(filterJson)),
                n -> 1);
    }

    @Override
    public Map<String, Object> runCommand(String commandJson) {
        return execute("command", "db.runCommand(" + commandJson + ")", Map.of(),
                () -> toMap(mongo.executeCommand(commandJson)),
                r -> 1);
    }

    // ---------- writes ----------

    @Override
    public void insertOne(String operation, String collection, String documentJson) {
        String shown = "db." + collection + ".insertOne(" + documentJson + ")";
        execute(operation, shown, Map.of(), () -> {
            translateDuplicate(() -> mongo.getCollection(collection).insertOne(Document.parse(documentJson)));
            return 1;
        }, n -> n);
    }

    @Override
    public WriteResult updateOne(String operation, String collection, String filterJson, String updateJson,
                                 String arrayFiltersJson) {
        String shown = "db." + collection + ".updateOne(" + filterJson + ", " + updateJson
                + (arrayFiltersJson == null ? "" : ", { \"arrayFilters\": " + arrayFiltersJson + " }") + ")";
        return execute(operation, shown, Map.of(), () -> {
            UpdateOptions options = new UpdateOptions();
            if (arrayFiltersJson != null) {
                options.arrayFilters(parseArray(arrayFiltersJson));
            }
            UpdateResult r = translateDuplicate(() -> mongo.getCollection(collection)
                    .updateOne(Document.parse(filterJson), Document.parse(updateJson), options));
            return new WriteResult(r.getMatchedCount(), r.getModifiedCount());
        }, r -> (int) r.modified());
    }

    @Override
    public Optional<Map<String, Object>> findOneAndUpdate(String operation, String collection, String filterJson,
                                                          String updateJson, boolean upsert) {
        String shown = "db." + collection + ".findOneAndUpdate(" + filterJson + ", " + updateJson
                + ", { \"upsert\": " + upsert + ", \"returnDocument\": \"after\" })";
        return execute(operation, shown, Map.of(), () -> Optional.ofNullable(mongo.getCollection(collection)
                        .findOneAndUpdate(Document.parse(filterJson), Document.parse(updateJson),
                                new FindOneAndUpdateOptions().upsert(upsert).returnDocument(ReturnDocument.AFTER)))
                .map(MongoDatabaseService::toMap),
                r -> r.isPresent() ? 1 : 0);
    }

    @Override
    public Optional<Map<String, Object>> findOneAndDelete(String operation, String collection, String filterJson) {
        String shown = "db." + collection + ".findOneAndDelete(" + filterJson + ")";
        return execute(operation, shown, Map.of(),
                () -> Optional.ofNullable(mongo.getCollection(collection).findOneAndDelete(Document.parse(filterJson)))
                        .map(MongoDatabaseService::toMap),
                r -> r.isPresent() ? 1 : 0);
    }

    /** A unique index violation (error 11000) becomes the driver-free {@link DuplicateKeyException}. */
    private static <T> T translateDuplicate(Supplier<T> call) {
        try {
            return call.get();
        } catch (MongoWriteException e) {
            if (e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY) {
                throw new DuplicateKeyException(e.getError().getMessage(), e);
            }
            throw e;
        }
    }

    private static List<Document> parseArray(String json) {
        return Document.parse("{\"a\": " + json + "}").getList("a", Document.class);
    }

    /** BSON document to plain Java: ObjectId to hex string, Date to ISO string, Decimal128 to BigDecimal. */
    private static Map<String, Object> toMap(Document doc) {
        Map<String, Object> m = new LinkedHashMap<>();
        doc.forEach((k, v) -> m.put(k, convert(v)));
        return m;
    }

    private static Object convert(Object v) {
        if (v instanceof Document d) return toMap(d);
        if (v instanceof List<?> l) return l.stream().map(MongoDatabaseService::convert).toList();
        if (v instanceof ObjectId id) return id.toHexString();
        if (v instanceof Date date) return date.toInstant().toString();
        if (v instanceof Decimal128 dec) return dec.bigDecimalValue();
        return v;
    }
}
