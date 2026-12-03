package ch.usi.studysystem.dal.mongo;

import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.student.StudentRecord;
import ch.usi.studysystem.domain.student.StudentRecord.CourseEntry;
import ch.usi.studysystem.domain.student.StudentRecord.Membership;
import ch.usi.studysystem.domain.student.StudentWriteRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link StudentWriteRepository} on the {@code students} collection. Each method is a single-document write, which
 * MongoDB applies atomically, so the standalone server (no replica set, no multi-document transactions) is enough.
 *
 * <p>Like the read repositories, queries are mongosh-style JSON sent through {@link MongoService}, so every write
 * shows up in the query inspector, the logs and Kibana, named after its step ({@code registerStudent},
 * {@code enrolCourse}, ...). Every value from a request is serialized by Jackson ({@link #json}), never pasted
 * into the JSON text.
 *
 * <p>Queries for the "7 MongoDB queries" of the assignment (the update type):
 * <ul>
 *   <li>{@link #addCourse}: {@code $push} guarded by a {@code $ne} filter on the embedded array (no double enrolment)</li>
 *   <li>{@link #setResult}: positional update with {@code arrayFilters} ({@code courses.$[e].grade})</li>
 * </ul>
 */
@Repository
public class MongoStudentWriteRepository implements StudentWriteRepository {

    static final String COLLECTION = "students";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final MongoService mongo;

    public MongoStudentWriteRepository(MongoService mongo) {
        this.mongo = mongo;
    }

    @Override
    public Optional<StudentRecord> find(String id) {
        return mongo.find(COLLECTION, "{ \"_id\": %s }".formatted(json(id))).stream()
                .findFirst()
                .map(MongoStudentWriteRepository::toRecord);
    }

    @Override
    public long maxStudentNumber() {
        // "student:1043" -> 1043; ids with another shape are ignored.
        String pipeline = """
                [
                  { "$match": { "_id": { "$regex": "^student:[0-9]+$" } } },
                  { "$group": { "_id": null, "max": { "$max": { "$toLong": { "$substrCP": [ "$_id", 8, 20 ] } } } } }
                ]""";
        return mongo.aggregate(COLLECTION, pipeline).stream()
                .findFirst()
                .map(r -> r.get("max") instanceof Number n ? n.longValue() : 0L)
                .orElse(0L);
    }

    @Override
    public boolean emailTaken(String email, String exceptId) {
        String filter = exceptId == null
                ? "{ \"email\": %s }".formatted(json(email))
                : "{ \"email\": %s, \"_id\": { \"$ne\": %s } }".formatted(json(email), json(exceptId));
        return mongo.count(COLLECTION, filter) > 0;
    }

    @Override
    public void insert(StudentRecord s) {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("_id", s.id());
        doc.put("firstName", s.firstName());
        doc.put("lastName", s.lastName());
        doc.put("email", s.email());
        doc.put("matriculationNumber", s.matriculationNumber());
        doc.put("startYear", s.startYear());
        Membership p = s.program();
        Map<String, Object> program = new LinkedHashMap<>();
        program.put("programId", p.programId());
        program.put("name", p.name());
        program.put("startYear", p.startYear());
        program.put("status", p.status());
        doc.put("program", program);
        doc.put("courses", List.of());
        mongo.insertOne("registerStudent", COLLECTION, json(doc));
    }

    @Override
    public boolean updateProfile(String id, String firstName, String lastName, String email) {
        String filter = "{ \"_id\": %s }".formatted(json(id));
        String update = """
                { "$set": { "firstName": %s, "lastName": %s, "email": %s } }"""
                .formatted(json(firstName), json(lastName), json(email));
        return mongo.updateOne("updateStudent", COLLECTION, filter, update, null).found();
    }

    @Override
    public Optional<Map<String, Object>> delete(String id) {
        return mongo.findOneAndDelete("deleteStudent", COLLECTION, "{ \"_id\": %s }".formatted(json(id)));
    }

    @Override
    public void restore(Map<String, Object> document) {
        mongo.insertOne("restoreStudent", COLLECTION, json(document));
    }

    @Override
    public boolean addCourse(String id, CourseEntry e) {
        // The guard lives in the filter, so check-and-write is one atomic step (no race between two requests).
        String filter = """
                { "_id": %s, "courses.courseId": { "$ne": %s } }""".formatted(json(id), json(e.courseId()));
        String update = """
                { "$push": { "courses": %s } }""".formatted(json(entry(e)));
        return mongo.updateOne("enrolCourse", COLLECTION, filter, update, null).found();
    }

    @Override
    public boolean removeCourse(String id, String courseId, String status) {
        // Filter on the element too: matchedCount == 0 then means "no such entry with that status".
        String filter = """
                { "_id": %s, "courses": { "$elemMatch": { "courseId": %s, "status": %s } } }"""
                .formatted(json(id), json(courseId), json(status));
        String update = """
                { "$pull": { "courses": { "courseId": %s, "status": %s } } }"""
                .formatted(json(courseId), json(status));
        return mongo.updateOne("unenrolCourse", COLLECTION, filter, update, null).found();
    }

    @Override
    public boolean setResult(String id, String courseId, String status, Double grade) {
        String filter = """
                { "_id": %s, "courses.courseId": %s }""".formatted(json(id), json(courseId));
        String update = """
                { "$set": { "courses.$[e].status": %s, "courses.$[e].grade": %s } }"""
                .formatted(json(status), json(grade));
        String arrayFilters = """
                [ { "e.courseId": %s } ]""".formatted(json(courseId));
        return mongo.updateOne("recordGrade", COLLECTION, filter, update, arrayFilters).found();
    }

    static Map<String, Object> entry(CourseEntry e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("courseId", e.courseId());
        m.put("title", e.title());
        if (e.ects() != null) {
            m.put("ects", e.ects());
        }
        m.put("semester", e.semester());
        m.put("status", e.status());
        m.put("grade", e.grade());
        return m;
    }

    @SuppressWarnings("unchecked")
    static StudentRecord toRecord(Map<String, Object> doc) {
        Map<String, Object> p = (Map<String, Object>) doc.get("program");
        Membership program = p == null ? null : new Membership(
                (String) p.get("programId"), (String) p.get("name"), integer(p.get("startYear")), (String) p.get("status"));
        List<Map<String, Object>> courses = (List<Map<String, Object>>) doc.getOrDefault("courses", List.of());
        return new StudentRecord(
                (String) doc.get("_id"),
                (String) doc.get("firstName"),
                (String) doc.get("lastName"),
                (String) doc.get("email"),
                (String) doc.get("matriculationNumber"),
                integer(doc.get("startYear")),
                program,
                courses.stream().map(c -> new CourseEntry(
                        (String) c.get("courseId"),
                        (String) c.get("title"),
                        decimal(c.get("ects")),
                        (String) c.get("semester"),
                        (String) c.get("status"),
                        decimal(c.get("grade")))).toList());
    }

    private static Integer integer(Object value) {
        return value instanceof Number n ? n.intValue() : null;
    }

    private static Double decimal(Object value) {
        return value instanceof Number n ? n.doubleValue() : null;
    }

    /** Any value as a JSON literal (strings escaped, null as null). */
    static String json(Object value) {
        return JSON.writeValueAsString(value);
    }
}
