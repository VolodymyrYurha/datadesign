package ch.usi.studysystem.dal.mongo;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.student.Student;
import ch.usi.studysystem.domain.student.StudentFilter;
import ch.usi.studysystem.domain.student.StudentRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link StudentRepository} on the {@code students} collection (plus {@code programs} for the ECTS a program
 * requires). Same approach as {@link MongoProgramRepository}: mongosh-style JSON sent through {@link MongoService},
 * so every query shows up in the query inspector, the logs and Kibana.
 *
 * <p>Queries here, for the "7 MongoDB queries" of the assignment:
 * <ul>
 *   <li>{@link #search}: computed study figures ({@code $filter} / {@code $sum} / {@code $avg} over the embedded
 *       courses), a {@code $lookup} into {@code programs}, a text match on the full name, sort + paging in one {@code $facet}</li>
 *   <li>{@link #findById}: the same figures for one student</li>
 *   <li>{@link #transcript}: {@code $unwind} of the embedded courses, ordered by semester</li>
 *   <li>{@link #semesters}: {@code $unwind} + {@code $group} per semester: ECTS gained and the mean grade</li>
 * </ul>
 */
@Repository
public class MongoStudentRepository implements StudentRepository {

    static final String COLLECTION = "students";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** The embedded course list, empty when missing. */
    private static final String COURSES = "{ \"$ifNull\": [ \"$courses\", [] ] }";

    /** Joins the ECTS the student's program requires (uses the programs _id index). */
    private static final String PROGRAM_LOOKUP = """
            { "$lookup": {
                  "from": "programs",
                  "localField": "program.programId",
                  "foreignField": "_id",
                  "pipeline": [ { "$project": { "ects": 1, "level": 1 } } ],
                  "as": "_prog" } }""";

    /** Step 1: the course lists by status. Step 2: the numbers from them. Shared by the list and the details query. */
    private static final String FIGURES = """
            { "$addFields": {
                  "_passed":   { "$filter": { "input": %1$s, "cond": { "$eq": [ "$$this.status", "passed" ] } } },
                  "_failed":   { "$filter": { "input": %1$s, "cond": { "$eq": [ "$$this.status", "failed" ] } } },
                  "_enrolled": { "$filter": { "input": %1$s, "cond": { "$eq": [ "$$this.status", "enrolled" ] } } },
                  "_sortName": { "$toLower": { "$concat": [ { "$ifNull": [ "$firstName", "" ] }, " ", { "$ifNull": [ "$lastName", "" ] } ] } },
                  "_fullName": { "$concat": [ "$firstName", " ", "$lastName" ] } } },
              { "$addFields": {
                  "programId": "$program.programId",
                  "programName": "$program.name",
                  "programStatus": "$program.status",
                  "programLevel": { "$arrayElemAt": [ "$_prog.level", 0 ] },
                  "programEcts": { "$arrayElemAt": [ "$_prog.ects", 0 ] },
                  "ectsPassed": { "$sum": "$_passed.ects" },
                  "ectsEnrolled": { "$sum": "$_enrolled.ects" },
                  "averageGrade": { "$round": [ { "$avg": "$courses.grade" }, 2 ] },
                  "coursesTaken": { "$size": %1$s },
                  "coursesPassed": { "$size": "$_passed" },
                  "coursesFailed": { "$size": "$_failed" } } }""".formatted(COURSES);

    private static final String CLEANUP = """
            { "$project": { "courses": 0, "program": 0, "_prog": 0, "_passed": 0, "_failed": 0, "_enrolled": 0, "_fullName": 0 } }""";

    private final MongoService mongo;

    public MongoStudentRepository(MongoService mongo) {
        this.mongo = mongo;
    }

    @Override
    public Page<Student> search(StudentFilter filter, PageRequest page, SortRequest sort) {
        String items = page.isAll()
                ? "{ \"$skip\": 0 }"
                : "{ \"$skip\": %d }, { \"$limit\": %d }".formatted(page.offset(), page.size());
        // The cheap, indexable conditions (program, status) run before the figures are computed; the text match
        // needs the computed full name, so it runs after.
        String pipeline = """
                [
                  { "$match": %s },
                  %s,
                  %s,
                  { "$match": %s },
                  { "$sort": %s },
                  %s,
                  { "$project": { "_sortName": 0 } },
                  { "$facet": {
                      "items": [ %s ],
                      "total": [ { "$count": "n" } ] } }
                ]""".formatted(baseMatch(filter), PROGRAM_LOOKUP, FIGURES, textMatch(filter), sortStage(sort), CLEANUP, items);
        List<Map<String, Object>> result = mongo.aggregate(COLLECTION, pipeline);
        return toPage(result.isEmpty() ? Map.of() : result.getFirst(), page);
    }

    /** Program and status conditions; every value from the user goes through {@link #quote}. */
    static String baseMatch(StudentFilter f) {
        List<String> conditions = new ArrayList<>();
        if (f.programId() != null) {
            // One id, or several separated by commas (programs that share a name, e.g. the Bachelor and the Master of Informatics).
            List<String> ids = java.util.Arrays.stream(f.programId().split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
            if (ids.size() == 1) {
                conditions.add("\"program.programId\": " + quote(ids.get(0)));
            } else if (ids.size() > 1) {
                conditions.add("\"program.programId\": { \"$in\": [ " + String.join(", ", ids.stream().map(MongoStudentRepository::quote).toList()) + " ] }");
            }
        }
        if (f.status() != null) {
            conditions.add("\"program.status\": " + quote(f.status()));
        }
        return conditions.isEmpty() ? "{}" : "{ " + String.join(", ", conditions) + " }";
    }

    /** Name ("First Last") or matriculation number contains the text. */
    static String textMatch(StudentFilter f) {
        if (f.q() == null || f.q().isBlank()) {
            return "{}";
        }
        String regex = quote(Pattern.quote(f.q().strip()));
        return "{ \"$or\": [ { \"_fullName\": { \"$regex\": %1$s, \"$options\": \"i\" } }, "
                .formatted(regex) + "{ \"matriculationNumber\": { \"$regex\": %1$s, \"$options\": \"i\" } } ] }".formatted(regex);
    }

    /** Allow-listed sort fields; ties fall back to the name and then the id so pages never overlap. */
    static String sortStage(SortRequest sort) {
        int dir = sort.mongoDirection();
        String field = sort.field() == null ? "name" : sort.field();
        String tail = "\"_sortName\": 1, \"_id\": 1";
        return switch (field) {
            case "matriculation" -> "{ \"matriculationNumber\": %d, %s }".formatted(dir, tail);
            case "level" -> "{ \"programLevel\": %d, %s }".formatted(dir, tail);
            case "program" -> "{ \"programName\": %d, %s }".formatted(dir, tail);
            case "start" -> "{ \"startYear\": %d, %s }".formatted(dir, tail);
            case "ects" -> "{ \"ectsPassed\": %d, %s }".formatted(dir, tail);
            case "average" -> "{ \"averageGrade\": %d, %s }".formatted(dir, tail);
            case "courses" -> "{ \"coursesTaken\": %d, %s }".formatted(dir, tail);
            default -> "{ \"_sortName\": %d, \"_id\": 1 }".formatted(dir);
        };
    }

    @Override
    public Optional<Student> findById(String id) {
        String pipeline = """
                [
                  { "$match": { "_id": %s } },
                  %s,
                  %s,
                  %s,
                  { "$project": { "_sortName": 0 } }
                ]""".formatted(quote(id), PROGRAM_LOOKUP, FIGURES, CLEANUP);
        return mongo.aggregate(COLLECTION, pipeline).stream().findFirst().map(MongoStudentRepository::toStudent);
    }

    @Override
    public List<TranscriptEntry> transcript(String id) {
        // Semester labels ("2024-fall", "2025-spring") already sort in time order as text.
        String pipeline = """
                [
                  { "$match": { "_id": %s } },
                  { "$unwind": "$courses" },
                  { "$project": {
                      "_id": 0,
                      "courseId": "$courses.courseId",
                      "title": "$courses.title",
                      "ects": "$courses.ects",
                      "semester": "$courses.semester",
                      "status": "$courses.status",
                      "grade": "$courses.grade" } },
                  { "$sort": { "semester": 1, "title": 1 } }
                ]""".formatted(quote(id));
        return mongo.aggregate(COLLECTION, pipeline).stream().map(MongoStudentRepository::toEntry).toList();
    }

    @Override
    public List<SemesterSummary> semesters(String id) {
        String pipeline = """
                [
                  { "$match": { "_id": %s } },
                  { "$unwind": "$courses" },
                  { "$group": {
                      "_id": "$courses.semester",
                      "courses": { "$sum": 1 },
                      "ectsPassed": { "$sum": { "$cond": [ { "$eq": [ "$courses.status", "passed" ] }, "$courses.ects", 0 ] } },
                      "averageGrade": { "$avg": "$courses.grade" } } },
                  { "$sort": { "_id": 1 } }
                ]""".formatted(quote(id));
        return mongo.aggregate(COLLECTION, pipeline).stream().map(MongoStudentRepository::toSemester).toList();
    }

    @SuppressWarnings("unchecked")
    static Page<Student> toPage(Map<String, Object> facet, PageRequest page) {
        List<Map<String, Object>> items = (List<Map<String, Object>>) facet.getOrDefault("items", List.of());
        List<Map<String, Object>> total = (List<Map<String, Object>>) facet.getOrDefault("total", List.of());
        long n = total.isEmpty() ? 0 : count(total.getFirst().get("n"));
        return Page.of(items.stream().map(MongoStudentRepository::toStudent).toList(), page, n);
    }

    static Student toStudent(Map<String, Object> doc) {
        return new Student(
                (String) doc.get("_id"),
                (String) doc.get("firstName"),
                (String) doc.get("lastName"),
                (String) doc.get("email"),
                (String) doc.get("matriculationNumber"),
                integer(doc.get("startYear")),
                (String) doc.get("programId"),
                (String) doc.get("programName"),
                (String) doc.get("programStatus"),
                (String) doc.get("programLevel"),
                integer(doc.get("programEcts")),
                decimal(doc.get("ectsPassed")),
                decimal(doc.get("ectsEnrolled")),
                decimal(doc.get("averageGrade")),
                integer(doc.get("coursesTaken")),
                integer(doc.get("coursesPassed")),
                integer(doc.get("coursesFailed")));
    }

    static TranscriptEntry toEntry(Map<String, Object> doc) {
        return new TranscriptEntry(
                (String) doc.get("courseId"),
                (String) doc.get("title"),
                decimal(doc.get("ects")),
                (String) doc.get("semester"),
                (String) doc.get("status"),
                decimal(doc.get("grade")));
    }

    static SemesterSummary toSemester(Map<String, Object> doc) {
        Double avg = decimal(doc.get("averageGrade"));
        return new SemesterSummary(
                (String) doc.get("_id"),
                (int) count(doc.get("courses")),
                decimal(doc.get("ectsPassed")) == null ? 0 : decimal(doc.get("ectsPassed")),
                avg == null ? null : Math.round(avg * 100) / 100.0);
    }

    private static Integer integer(Object value) {
        return value instanceof Number n ? n.intValue() : null;
    }

    private static Double decimal(Object value) {
        return value instanceof Number n ? n.doubleValue() : null;
    }

    private static long count(Object value) {
        return value instanceof Number n ? n.longValue() : 0;
    }

    /** User input goes into the JSON as a properly escaped string literal, never pasted raw. */
    static String quote(String value) {
        return JSON.writeValueAsString(value);
    }
}
