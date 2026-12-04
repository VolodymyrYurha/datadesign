package ch.usi.studysystem.dal.mongo;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.course.CourseStats.GradeCount;
import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramCourse;
import ch.usi.studysystem.domain.program.ProgramFilter;
import ch.usi.studysystem.domain.program.ProgramRepository;
import ch.usi.studysystem.domain.program.ProgramStats;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link ProgramRepository} on the {@code programs} collection (plus {@code courses} for the curriculum and
 * {@code students} for the counts and stats). Same approach as {@link MongoCourseRepository}: mongosh-style JSON
 * sent through {@link MongoService}, so every query shows up in the query inspector, the logs and Kibana.
 *
 * <p>Queries here, for the "7 MongoDB queries" of the assignment:
 * <ul>
 *   <li>{@link #search}: computed fields ({@code $size} + {@code $filter} over the embedded courses) and a
 *       correlated {@code $lookup} that counts each program's students, then sort + paging in one {@code $facet}</li>
 *   <li>{@link #findById}: the same counts for one program, with the description</li>
 *   <li>{@link #curriculum}: from the {@code courses} side, {@code $unwind} the embedded program links and keep the
 *       ones of this program (the reverse of the embedded list in {@code programs})</li>
 *   <li>{@link #stats}: {@code $facet} over the program's students: status counts, cohorts by start year, and
 *       {@code $unwind} of their courses for pass/fail, average grade and the grade distribution</li>
 * </ul>
 */
@Repository
public class MongoProgramRepository implements ProgramRepository {

    static final String COLLECTION = "programs";
    static final String COURSES = "courses";
    static final String STUDENTS = "students";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Counts computed from the embedded course list; shared by the list and the details query. */
    private static final String COUNT_FIELDS = """
            "courseCount": { "$size": { "$ifNull": [ "$courses", [] ] } },
                  "compulsoryCount": { "$size": { "$filter": { "input": { "$ifNull": [ "$courses", [] ] }, "cond": { "$eq": [ "$$this.type", "compulsory" ] } } } },
                  "electiveCount": { "$size": { "$filter": { "input": { "$ifNull": [ "$courses", [] ] }, "cond": { "$eq": [ "$$this.type", "elective" ] } } } },
                  "studentCount": { "$ifNull": [ { "$arrayElemAt": [ "$_students.n", 0 ] }, 0 ] }""";

    /** Joins the number of students enrolled in the program (uses the students.program.programId index). */
    private static final String STUDENT_LOOKUP = """
            { "$lookup": {
                  "from": "students",
                  "localField": "_id",
                  "foreignField": "program.programId",
                  "pipeline": [ { "$count": "n" } ],
                  "as": "_students" } }""";

    private final MongoService mongo;

    public MongoProgramRepository(MongoService mongo) {
        this.mongo = mongo;
    }

    @Override
    public Page<Program> search(ProgramFilter filter, PageRequest page, SortRequest sort) {
        String items = page.isAll()
                ? "{ \"$skip\": 0 }"
                : "{ \"$skip\": %d }, { \"$limit\": %d }".formatted(page.offset(), page.size());
        String pipeline = """
                [
                  { "$match": %s },
                  %s,
                  { "$addFields": {
                      %s,
                      "_sortName": { "$toLower": "$name" } } },
                  { "$sort": %s },
                  { "$project": { "courses": 0, "description": 0, "_students": 0, "_sortName": 0 } },
                  { "$facet": {
                      "items": [ %s ],
                      "total": [ { "$count": "n" } ] } }
                ]""".formatted(matchStage(filter), STUDENT_LOOKUP, COUNT_FIELDS, sortStage(sort), items);
        List<Map<String, Object>> result = mongo.aggregate(COLLECTION, pipeline);
        return toPage(result.isEmpty() ? Map.of() : result.getFirst(), page);
    }

    /** The {@code $match} document. Every value from the user goes through {@link #quote}. */
    static String matchStage(ProgramFilter f) {
        List<String> conditions = new ArrayList<>();
        if (f.level() != null) {
            conditions.add("\"level\": " + quote(f.level()));
        }
        if (f.q() != null && !f.q().isBlank()) {
            conditions.add("\"name\": { \"$regex\": " + quote(Pattern.quote(f.q().strip())) + ", \"$options\": \"i\" }");
        }
        return conditions.isEmpty() ? "{}" : "{ " + String.join(", ", conditions) + " }";
    }

    /** Allow-listed sort fields; ties fall back to the name and then the id so pages never overlap. */
    static String sortStage(SortRequest sort) {
        int dir = sort.mongoDirection();
        String field = sort.field() == null ? "name" : sort.field();
        return switch (field) {
            case "level" -> "{ \"level\": %d, \"_sortName\": 1, \"_id\": 1 }".formatted(dir);
            case "ects" -> "{ \"ects\": %d, \"_sortName\": 1, \"_id\": 1 }".formatted(dir);
            case "duration" -> "{ \"durationSemesters\": %d, \"_sortName\": 1, \"_id\": 1 }".formatted(dir);
            case "courses" -> "{ \"courseCount\": %d, \"_sortName\": 1, \"_id\": 1 }".formatted(dir);
            case "students" -> "{ \"studentCount\": %d, \"_sortName\": 1, \"_id\": 1 }".formatted(dir);
            default -> "{ \"_sortName\": %d, \"_id\": 1 }".formatted(dir);
        };
    }

    @Override
    public Optional<Program> findById(String id) {
        String pipeline = """
                [
                  { "$match": { "_id": %s } },
                  %s,
                  { "$addFields": {
                      %s } },
                  { "$project": { "courses": 0, "_students": 0 } }
                ]""".formatted(quote(id), STUDENT_LOOKUP, COUNT_FIELDS);
        return mongo.aggregate(COLLECTION, pipeline).stream().findFirst().map(MongoProgramRepository::toProgram);
    }

    @Override
    public List<ProgramCourse> curriculum(String id) {
        // Read from the courses side: each course embeds the programs that include it. The first $match uses the
        // programs.programId index; after $unwind the second one keeps only this program's link of each course.
        String pipeline = """
                [
                  { "$match": { "programs.programId": %1$s } },
                  { "$unwind": "$programs" },
                  { "$match": { "programs.programId": %1$s } },
                  { "$project": {
                      "_id": 0,
                      "courseId": "$_id",
                      "title": 1,
                      "type": "$programs.type",
                      "studyYear": "$programs.studyYear",
                      "semester": 1,
                      "ects": 1,
                      "language": 1 } },
                  { "$sort": { "studyYear": 1, "type": 1, "title": 1 } }
                ]""".formatted(quote(id));
        return mongo.aggregate(COURSES, pipeline).stream().map(MongoProgramRepository::toProgramCourse).toList();
    }

    @Override
    public ProgramStats stats(String id) {
        String pipeline = """
                [
                  { "$match": { "program.programId": %s } },
                  { "$facet": {
                      "summary": [ { "$group": {
                          "_id": null,
                          "students":  { "$sum": 1 },
                          "active":    { "$sum": { "$cond": [ { "$eq": [ "$program.status", "active" ] }, 1, 0 ] } },
                          "graduated": { "$sum": { "$cond": [ { "$eq": [ "$program.status", "graduated" ] }, 1, 0 ] } } } } ],
                      "cohorts": [
                          { "$group": { "_id": "$program.startYear", "n": { "$sum": 1 } } },
                          { "$sort": { "_id": 1 } } ],
                      "results": [
                          { "$unwind": "$courses" },
                          { "$match": { "courses.status": { "$in": [ "passed", "failed" ] } } },
                          { "$group": {
                              "_id": null,
                              "passed": { "$sum": { "$cond": [ { "$eq": [ "$courses.status", "passed" ] }, 1, 0 ] } },
                              "failed": { "$sum": { "$cond": [ { "$eq": [ "$courses.status", "failed" ] }, 1, 0 ] } },
                              "averageGrade": { "$avg": "$courses.grade" } } } ],
                      "grades": [
                          { "$unwind": "$courses" },
                          { "$match": { "courses.grade": { "$type": "number" } } },
                          { "$group": { "_id": "$courses.grade", "n": { "$sum": 1 } } },
                          { "$sort": { "_id": 1 } } ] } }
                ]""".formatted(quote(id));
        List<Map<String, Object>> result = mongo.aggregate(STUDENTS, pipeline);
        return result.isEmpty() ? ProgramStats.empty() : toStats(result.getFirst());
    }

    @SuppressWarnings("unchecked")
    static ProgramStats toStats(Map<String, Object> facet) {
        List<Map<String, Object>> summary = (List<Map<String, Object>>) facet.getOrDefault("summary", List.of());
        if (summary.isEmpty()) {
            return ProgramStats.empty();
        }
        Map<String, Object> s = summary.getFirst();
        List<Map<String, Object>> results = (List<Map<String, Object>>) facet.getOrDefault("results", List.of());
        Map<String, Object> r = results.isEmpty() ? Map.of() : results.getFirst();
        List<Map<String, Object>> grades = (List<Map<String, Object>>) facet.getOrDefault("grades", List.of());
        List<Map<String, Object>> cohorts = (List<Map<String, Object>>) facet.getOrDefault("cohorts", List.of());
        Double avg = r.get("averageGrade") instanceof Number n ? Math.round(n.doubleValue() * 100) / 100.0 : null;
        return new ProgramStats(
                count(s.get("students")),
                count(s.get("active")),
                count(s.get("graduated")),
                count(r.get("passed")),
                count(r.get("failed")),
                avg,
                grades.stream()
                        .filter(b -> b.get("_id") instanceof Number)
                        .map(b -> new GradeCount(((Number) b.get("_id")).doubleValue(), count(b.get("n"))))
                        .toList(),
                cohorts.stream()
                        .filter(c -> c.get("_id") instanceof Number)
                        .map(c -> new ProgramStats.Cohort(((Number) c.get("_id")).intValue(), count(c.get("n"))))
                        .toList());
    }

    @SuppressWarnings("unchecked")
    static Page<Program> toPage(Map<String, Object> facet, PageRequest page) {
        List<Map<String, Object>> items = (List<Map<String, Object>>) facet.getOrDefault("items", List.of());
        List<Map<String, Object>> total = (List<Map<String, Object>>) facet.getOrDefault("total", List.of());
        long n = total.isEmpty() ? 0 : count(total.getFirst().get("n"));
        return Page.of(items.stream().map(MongoProgramRepository::toProgram).toList(), page, n);
    }

    static Program toProgram(Map<String, Object> doc) {
        return new Program(
                (String) doc.get("_id"),
                (String) doc.get("name"),
                (String) doc.get("level"),
                integer(doc.get("ects")),
                integer(doc.get("durationSemesters")),
                (String) doc.get("language"),
                cleanDescription((String) doc.get("description")),
                integer(doc.get("courseCount")),
                integer(doc.get("compulsoryCount")),
                integer(doc.get("electiveCount")),
                doc.get("studentCount") instanceof Number n ? n.longValue() : null);
    }

    static ProgramCourse toProgramCourse(Map<String, Object> doc) {
        return new ProgramCourse(
                (String) doc.get("courseId"),
                (String) doc.get("title"),
                (String) doc.get("type"),
                integer(doc.get("studyYear")),
                (String) doc.get("semester"),
                doc.get("ects") instanceof Number n ? n.doubleValue() : null,
                (String) doc.get("language"));
    }

    /**
     * The scraped description ends with the USI page footer ("Links", "Website", address, newsletter...), and
     * every inline link of the page left a line break ("offered in\nLugano\n, profiting"). The footer is cut
     * off and the breaks become spaces. A data fix in the scraper would be better; this keeps the page clean meanwhile.
     */
    static String cleanDescription(String text) {
        if (text == null) {
            return null;
        }
        int cut = text.indexOf("\nLinks\n");
        String clean = (cut >= 0 ? text.substring(0, cut) : text)
                .replaceAll("\\s*\\n\\s*", " ")
                .replaceAll(" ([,.;:)])", "$1")
                .replace("( ", "(")
                .strip();
        return clean.isEmpty() ? null : clean;
    }

    private static Integer integer(Object value) {
        return value instanceof Number n ? n.intValue() : null;
    }

    private static long count(Object value) {
        return value instanceof Number n ? n.longValue() : 0;
    }

    /** User input goes into the JSON as a properly escaped string literal, never pasted raw. */
    static String quote(String value) {
        return JSON.writeValueAsString(value);
    }
}
