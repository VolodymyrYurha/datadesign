package ch.usi.studysystem.dal.mongo;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.course.Course;
import ch.usi.studysystem.domain.course.CourseFilter;
import ch.usi.studysystem.domain.course.CourseRepository;
import ch.usi.studysystem.domain.course.CourseStats;
import ch.usi.studysystem.domain.db.MongoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link CourseRepository} on the {@code courses} collection (and {@code students} for the stats).
 * Same approach as {@link MongoProfessorRepository}: the queries are mongosh-style JSON sent through
 * {@link MongoService}, so each one shows up in the query inspector, the logs and Kibana.
 *
 * <p>Queries here, for the "7 MongoDB queries" of the assignment:
 * <ul>
 *   <li>{@link #search}: filter (semester, embedded program id, title regex or {@code $text}) + sort + paging in one {@code $facet}</li>
 *   <li>{@link #findById}: two {@code $lookup}s, into {@code programs} (level) and {@code professors} (position)</li>
 *   <li>{@link #stats}: {@code $unwind} the students' embedded courses, {@code $group} for pass rate and average,
 *       and a second {@code $group} by exact grade for the distribution chart</li>
 * </ul>
 */
@Repository
public class MongoCourseRepository implements CourseRepository {

    static final String COLLECTION = "courses";
    static final String STUDENTS = "students";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final MongoService mongo;

    public MongoCourseRepository(MongoService mongo) {
        this.mongo = mongo;
    }

    @Override
    public Page<Course> search(CourseFilter filter, PageRequest page, SortRequest sort) {
        String items = page.isAll()
                ? "{ \"$skip\": 0 }"
                : "{ \"$skip\": %d }, { \"$limit\": %d }".formatted(page.offset(), page.size());
        // Long texts are not needed in the table, so they are dropped before $facet to keep the response small.
        String pipeline = """
                [
                  { "$match": %s },
                  { "$addFields": {
                      "_sortTitle": { "$toLower": "$title" },
                      "_sortProfessor": { "$toLower": { "$ifNull": [ { "$arrayElemAt": [ "$professors.name", 0 ] }, "~" ] } } } },
                  { "$sort": %s },
                  { "$project": { "_sortTitle": 0, "_sortProfessor": 0, "description": 0, "objectives": 0, "examInfo": 0 } },
                  { "$facet": {
                      "items": [ %s ],
                      "total": [ { "$count": "n" } ] } }
                ]""".formatted(matchStage(filter), sortStage(sort), items);
        List<Map<String, Object>> result = mongo.aggregate(COLLECTION, pipeline);
        return toPage(result.isEmpty() ? Map.of() : result.getFirst(), page);
    }

    /** The {@code $match} document. Every value from the user goes through {@link #quote}. */
    static String matchStage(CourseFilter f) {
        List<String> conditions = new ArrayList<>();
        if (f.semester() != null) {
            conditions.add("\"semester\": " + quote(f.semester()));
        }
        if (f.programId() != null) {
            // One id, or several separated by commas (courses of any of these programs).
            List<String> ids = java.util.Arrays.stream(f.programId().split(",")).map(String::strip).filter(x -> !x.isEmpty()).toList();
            if (ids.size() == 1) {
                conditions.add("\"programs.programId\": " + quote(ids.get(0)));
            } else if (ids.size() > 1) {
                conditions.add("\"programs.programId\": { \"$in\": [ " + String.join(", ", ids.stream().map(MongoCourseRepository::quote).toList()) + " ] }");
            }
        }
        if (f.q() != null && !f.q().isBlank()) {
            conditions.add(f.fullText()
                    // $text uses the course_text index (title, description, objectives): whole words, stemmed.
                    ? "\"$text\": { \"$search\": " + quote(f.q()) + " }"
                    : "\"title\": { \"$regex\": " + quote(Pattern.quote(f.q().strip())) + ", \"$options\": \"i\" }");
        }
        return conditions.isEmpty() ? "{}" : "{ " + String.join(", ", conditions) + " }";
    }

    /** Allow-listed sort fields; ties fall back to the title and then the id so pages never overlap. */
    static String sortStage(SortRequest sort) {
        int dir = sort.mongoDirection();
        String field = sort.field() == null ? "title" : sort.field();
        return switch (field) {
            case "semester" -> "{ \"semester\": %d, \"_sortTitle\": 1, \"_id\": 1 }".formatted(dir);
            case "ects" -> "{ \"ects\": %d, \"_sortTitle\": 1, \"_id\": 1 }".formatted(dir);
            case "language" -> "{ \"language\": %d, \"_sortTitle\": 1, \"_id\": 1 }".formatted(dir);
            case "professors" -> "{ \"_sortProfessor\": %d, \"_sortTitle\": 1, \"_id\": 1 }".formatted(dir);
            default -> "{ \"_sortTitle\": %d, \"_id\": 1 }".formatted(dir);
        };
    }

    @Override
    public Optional<Course> findById(String id) {
        // $lookup is MongoDB's join: for each embedded program summary fetch the program's level, and for each
        // embedded professor summary the professor's position (for the seniority badge).
        String pipeline = """
                [
                  { "$match": { "_id": %s } },
                  { "$lookup": {
                      "from": "programs",
                      "localField": "programs.programId",
                      "foreignField": "_id",
                      "pipeline": [ { "$project": { "level": 1 } } ],
                      "as": "_programDocs" } },
                  { "$lookup": {
                      "from": "professors",
                      "localField": "professors.professorId",
                      "foreignField": "_id",
                      "pipeline": [ { "$project": { "position": 1 } } ],
                      "as": "_professorDocs" } }
                ]""".formatted(quote(id));
        return mongo.aggregate(COLLECTION, pipeline).stream().findFirst().map(MongoCourseRepository::toCourse);
    }

    @Override
    public CourseStats stats(String id) {
        // The first $match uses the courses.courseId index to find the students; after $unwind the second one
        // keeps only this course's entry of each student.
        String pipeline = """
                [
                  { "$match": { "courses.courseId": %1$s } },
                  { "$unwind": "$courses" },
                  { "$match": { "courses.courseId": %1$s } },
                  { "$facet": {
                      "summary": [ { "$group": {
                          "_id": null,
                          "students": { "$sum": 1 },
                          "passed":   { "$sum": { "$cond": [ { "$eq": [ "$courses.status", "passed" ] }, 1, 0 ] } },
                          "failed":   { "$sum": { "$cond": [ { "$eq": [ "$courses.status", "failed" ] }, 1, 0 ] } },
                          "enrolled": { "$sum": { "$cond": [ { "$eq": [ "$courses.status", "enrolled" ] }, 1, 0 ] } },
                          "averageGrade": { "$avg": "$courses.grade" } } } ],
                      "grades": [
                          { "$match": { "courses.grade": { "$type": "number" } } },
                          { "$group": { "_id": "$courses.grade", "n": { "$sum": 1 } } },
                          { "$sort": { "_id": 1 } } ] } }
                ]""".formatted(quote(id));
        List<Map<String, Object>> result = mongo.aggregate(STUDENTS, pipeline);
        return result.isEmpty() ? CourseStats.empty() : toStats(result.getFirst());
    }

    @SuppressWarnings("unchecked")
    static CourseStats toStats(Map<String, Object> facet) {
        List<Map<String, Object>> summary = (List<Map<String, Object>>) facet.getOrDefault("summary", List.of());
        if (summary.isEmpty()) {
            return CourseStats.empty();
        }
        Map<String, Object> s = summary.getFirst();
        List<Map<String, Object>> grades = (List<Map<String, Object>>) facet.getOrDefault("grades", List.of());
        Double avg = s.get("averageGrade") instanceof Number n ? Math.round(n.doubleValue() * 100) / 100.0 : null;
        return new CourseStats(
                count(s.get("students")),
                count(s.get("passed")),
                count(s.get("failed")),
                count(s.get("enrolled")),
                avg,
                grades.stream()
                        .filter(b -> b.get("_id") instanceof Number)
                        .map(b -> new CourseStats.GradeCount(((Number) b.get("_id")).doubleValue(), count(b.get("n"))))
                        .toList());
    }

    @SuppressWarnings("unchecked")
    static Page<Course> toPage(Map<String, Object> facet, PageRequest page) {
        List<Map<String, Object>> items = (List<Map<String, Object>>) facet.getOrDefault("items", List.of());
        List<Map<String, Object>> total = (List<Map<String, Object>>) facet.getOrDefault("total", List.of());
        long n = total.isEmpty() ? 0 : count(total.getFirst().get("n"));
        return Page.of(items.stream().map(MongoCourseRepository::toCourse).toList(), page, n);
    }

    @SuppressWarnings("unchecked")
    static Course toCourse(Map<String, Object> doc) {
        List<Map<String, Object>> profs = (List<Map<String, Object>>) doc.getOrDefault("professors", List.of());
        List<Map<String, Object>> programs = (List<Map<String, Object>>) doc.getOrDefault("programs", List.of());
        List<Map<String, Object>> prereqs = (List<Map<String, Object>>) doc.getOrDefault("prerequisites", List.of());
        List<Map<String, Object>> programDocs = (List<Map<String, Object>>) doc.getOrDefault("_programDocs", List.of());
        List<Map<String, Object>> professorDocs = (List<Map<String, Object>>) doc.getOrDefault("_professorDocs", List.of());
        Map<Object, Object> positions = professorDocs.stream()
                .filter(p -> p.get("position") != null)
                .collect(Collectors.toMap(p -> p.get("_id"), p -> p.get("position"), (a, b) -> a));
        Map<Object, Object> levels = programDocs.stream()
                .filter(p -> p.get("level") != null)
                .collect(Collectors.toMap(p -> p.get("_id"), p -> p.get("level"), (a, b) -> a));
        return new Course(
                (String) doc.get("_id"),
                (String) doc.get("title"),
                (String) doc.get("semester"),
                doc.get("ects") instanceof Number n ? n.doubleValue() : null,
                (String) doc.get("language"),
                (String) doc.get("description"),
                (String) doc.get("objectives"),
                (String) doc.get("examInfo"),
                (String) doc.get("url"),
                profs.stream()
                        .map(p -> new Course.Teacher((String) p.get("professorId"), (String) p.get("name"), (String) p.get("role"),
                                (String) positions.get(p.get("professorId"))))
                        .toList(),
                programs.stream()
                        .map(p -> new Course.ProgramLink(
                                (String) p.get("programId"),
                                (String) p.get("name"),
                                (String) levels.get(p.get("programId")),
                                (String) p.get("type"),
                                p.get("studyYear") instanceof Number y ? y.intValue() : null))
                        .toList(),
                prereqs.stream()
                        .map(p -> new Course.CourseRef((String) p.get("courseId"), (String) p.get("title")))
                        .toList());
    }

    private static long count(Object value) {
        return value instanceof Number n ? n.longValue() : 0;
    }

    /** User input goes into the JSON as a properly escaped string literal, never pasted raw. */
    static String quote(String value) {
        return JSON.writeValueAsString(value);
    }
}
