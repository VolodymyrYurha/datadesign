package ch.usi.studysystem.dal.mongo;

import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

/** {@link ProgramRepository} on the {@code programs} collection. */
@Repository
public class MongoProgramRepository implements ProgramRepository {

    static final String COLLECTION = "programs";

    private final MongoService mongo;

    public MongoProgramRepository(MongoService mongo) {
        this.mongo = mongo;
    }

    @Override
    public List<Program> findAll() {
        // $project keeps the response small: the embedded course list and the long description are not needed.
        String pipeline = """
                [
                  { "$project": { "name": 1, "level": 1, "ects": 1, "durationSemesters": 1, "language": 1 } },
                  { "$sort": { "level": 1, "name": 1 } }
                ]""";
        return mongo.aggregate(COLLECTION, pipeline).stream().map(MongoProgramRepository::toProgram).toList();
    }

    static Program toProgram(Map<String, Object> doc) {
        return new Program(
                (String) doc.get("_id"),
                (String) doc.get("name"),
                (String) doc.get("level"),
                doc.get("ects") instanceof Number n ? n.intValue() : null,
                doc.get("durationSemesters") instanceof Number n ? n.intValue() : null,
                (String) doc.get("language"));
    }
}
