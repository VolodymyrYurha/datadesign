package ch.usi.studysystem.dal.neo4j;

import ch.usi.studysystem.domain.course.CourseGraphRepository;
import ch.usi.studysystem.domain.course.CourseStep;
import ch.usi.studysystem.domain.db.Neo4jService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

/**
 * {@link CourseGraphRepository} on Neo4j: {@code (:Course)-[:REQUIRES]->(:Course)} edges.
 *
 * <p>The first Cypher repository, and the pattern for the next ones: the query is a constant string, every
 * value from outside is a {@code $parameter} (never concatenated), and it goes through {@link Neo4jService},
 * so it is timed, logged and shown in the query inspector like the Mongo queries.
 *
 * <p>Both queries use a variable-length path ({@code *1..10}): Neo4j follows REQUIRES edges any number of
 * hops, which in MongoDB would need a {@code $graphLookup}. The cap of 10 is only a safety net; the data
 * has no cycles and chains are short.
 */
@Repository
public class Neo4jCourseGraphRepository implements CourseGraphRepository {

    /**
     * All courses reachable over REQUIRES from the course, with the shortest distance. {@code links} are the
     * chain courses (or the course itself) that require each one directly, so the UI can draw the edges.
     */
    static final String PREREQUISITES = """
            MATCH path = (c:Course {id: $id})-[:REQUIRES*1..10]->(p:Course)
            WITH c, p, min(length(path)) AS depth
            OPTIONAL MATCH (n:Course)-[:REQUIRES]->(p)
            WHERE n = c OR EXISTS { (c)-[:REQUIRES*1..10]->(n) }
            RETURN p.id AS id, p.name AS title, depth, collect(DISTINCT n.id) AS links
            ORDER BY depth, title""";

    /** The same walk in the other direction: courses that (indirectly) require this one. */
    static final String UNLOCKS = """
            MATCH path = (c:Course {id: $id})<-[:REQUIRES*1..10]-(u:Course)
            WITH c, u, min(length(path)) AS depth
            OPTIONAL MATCH (u)-[:REQUIRES]->(n:Course)
            WHERE n = c OR EXISTS { (n)-[:REQUIRES*1..10]->(c) }
            RETURN u.id AS id, u.name AS title, depth, collect(DISTINCT n.id) AS links
            ORDER BY depth, title""";

    private final Neo4jService neo4j;

    public Neo4jCourseGraphRepository(Neo4jService neo4j) {
        this.neo4j = neo4j;
    }

    @Override
    public List<CourseStep> prerequisites(String courseId) {
        return neo4j.query(PREREQUISITES, Map.of("id", courseId)).stream().map(Neo4jCourseGraphRepository::toStep).toList();
    }

    @Override
    public List<CourseStep> unlocks(String courseId) {
        return neo4j.query(UNLOCKS, Map.of("id", courseId)).stream().map(Neo4jCourseGraphRepository::toStep).toList();
    }

    @SuppressWarnings("unchecked")
    static CourseStep toStep(Map<String, Object> row) {
        List<Object> links = (List<Object>) row.getOrDefault("links", List.of());
        return new CourseStep(
                (String) row.get("id"),
                (String) row.get("title"),
                ((Number) row.get("depth")).intValue(),
                links.stream().map(String::valueOf).toList());
    }
}
