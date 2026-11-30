package ch.usi.studysystem.dal.mongo;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.professor.Professor;
import ch.usi.studysystem.domain.professor.ProfessorRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link ProfessorRepository} on the {@code professors} collection.
 *
 * <p>It does not touch the Mongo driver: it writes the query as mongosh-style JSON and sends it through
 * {@link MongoService}, so every query is timed, logged, shown in the frontend inspector and written to
 * Elasticsearch without any code here. This class only knows the query and how to map a document.
 */
@Repository
public class MongoProfessorRepository implements ProfessorRepository {

    static final String COLLECTION = "professors";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final MongoService mongo;

    public MongoProfessorRepository(MongoService mongo) {
        this.mongo = mongo;
    }

    @Override
    public Page<Professor> search(String name, PageRequest page, SortRequest sort) {
        String match = (name == null || name.isBlank())
                ? "{}"
                : """
                  { "$or": [
                      { "lastName":  { "$regex": %1$s, "$options": "i" } },
                      { "firstName": { "$regex": %1$s, "$options": "i" } } ] }""".formatted(quote(Pattern.quote(name.strip())));
        String items = page.isAll()
                ? "{ \"$skip\": 0 }"
                : "{ \"$skip\": %d }, { \"$limit\": %d }".formatted(page.offset(), page.size());
        // $sort is case-sensitive, so names are sorted on a lower-cased copy ("de Rossi" next to "De Rossi").
        // One round trip: $facet returns the requested page and the total count side by side.
        String pipeline = """
                [
                  { "$match": %s },
                  { "$addFields": {
                      "_sortName": { "$toLower": { "$concat": [ { "$ifNull": [ "$firstName", "" ] }, " ", { "$ifNull": [ "$lastName", "" ] } ] } },
                      "_sortPosition": %s,
                      "_courseCount": { "$size": { "$ifNull": [ "$courses", [] ] } } } },
                  { "$sort": %s },
                  { "$project": { "_sortName": 0, "_sortPosition": 0, "_courseCount": 0 } },
                  { "$facet": {
                      "items": [ %s ],
                      "total": [ { "$count": "n" } ] } }
                ]""".formatted(match, SENIORITY, sortStage(sort), items);
        List<Map<String, Object>> result = mongo.aggregate(COLLECTION, pipeline);
        return toPage(result.isEmpty() ? Map.of() : result.getFirst(), page);
    }

    /**
     * Seniority rank of a position, 1 (PhD student / assistant) to 7 (full professor), 0 when unknown.
     * Sorting by "position" uses this ladder instead of the alphabet, so "Full Professor" is not next to "External PhD student".
     * The frontend uses the same ladder for the cold-to-hot position badge ({@code FrontEnd/src/format.ts}).
     */
    static final String SENIORITY = """
            { "$switch": { "branches": [
                { "case": { "$regexMatch": { "input": { "$ifNull": [ "$position", "" ] }, "regex": "^full professor", "options": "i" } }, "then": 7 },
                { "case": { "$regexMatch": { "input": { "$ifNull": [ "$position", "" ] }, "regex": "^associate professor", "options": "i" } }, "then": 6 },
                { "case": { "$regexMatch": { "input": { "$ifNull": [ "$position", "" ] }, "regex": "^assistant professor", "options": "i" } }, "then": 5 },
                { "case": { "$regexMatch": { "input": { "$ifNull": [ "$position", "" ] }, "regex": "professor", "options": "i" } }, "then": 4 },
                { "case": { "$regexMatch": { "input": { "$ifNull": [ "$position", "" ] }, "regex": "lecturer", "options": "i" } }, "then": 3 },
                { "case": { "$regexMatch": { "input": { "$ifNull": [ "$position", "" ] }, "regex": "post-?doc|researcher", "options": "i" } }, "then": 2 },
                { "case": { "$regexMatch": { "input": { "$ifNull": [ "$position", "" ] }, "regex": "ph.?d|assistant", "options": "i" } }, "then": 1 } ],
              "default": 0 } }""";

    /**
     * Allow-listed sort fields. Ties fall back to the name and then the id, so pages never overlap.
     * Unknown fields sort by name.
     */
    static String sortStage(SortRequest sort) {
        int dir = sort.mongoDirection();
        String field = sort.field() == null ? "name" : sort.field();
        return switch (field) {
            case "position" -> "{ \"_sortPosition\": %d, \"_sortName\": 1, \"_id\": 1 }".formatted(dir);
            case "courses" -> "{ \"_courseCount\": %d, \"_sortName\": 1, \"_id\": 1 }".formatted(dir);
            default -> "{ \"_sortName\": %d, \"_id\": 1 }".formatted(dir);
        };
    }

    /** Reads the {@code { items: [...], total: [{ n: 61 }] }} document that the $facet stage returns. */
    @SuppressWarnings("unchecked")
    static Page<Professor> toPage(Map<String, Object> facet, PageRequest page) {
        List<Map<String, Object>> items = (List<Map<String, Object>>) facet.getOrDefault("items", List.of());
        List<Map<String, Object>> total = (List<Map<String, Object>>) facet.getOrDefault("total", List.of());
        long count = total.isEmpty() ? 0 : ((Number) total.getFirst().get("n")).longValue();
        return Page.of(items.stream().map(MongoProfessorRepository::toProfessor).toList(), page, count);
    }

    @Override
    public Optional<Professor> findById(String id) {
        return mongo.find(COLLECTION, "{ \"_id\": " + quote(id) + " }").stream()
                .findFirst()
                .map(MongoProfessorRepository::toProfessor);
    }

    /** User input goes into the JSON as a properly escaped string literal, never pasted raw. */
    private static String quote(String value) {
        return JSON.writeValueAsString(value);
    }

    @SuppressWarnings("unchecked")
    static Professor toProfessor(Map<String, Object> doc) {
        List<Map<String, Object>> courses = (List<Map<String, Object>>) doc.getOrDefault("courses", List.of());
        return new Professor(
                (String) doc.get("_id"),
                (String) doc.get("firstName"),
                (String) doc.get("lastName"),
                (String) doc.get("position"),
                (String) doc.get("profileUrl"),
                courses.stream()
                        .map(c -> new Professor.TaughtCourse(
                                (String) c.get("courseId"), (String) c.get("title"), (String) c.get("role")))
                        .toList());
    }
}
