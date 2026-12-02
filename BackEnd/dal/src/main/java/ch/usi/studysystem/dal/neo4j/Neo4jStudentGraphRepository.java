package ch.usi.studysystem.dal.neo4j;

import ch.usi.studysystem.domain.db.Neo4jService;
import ch.usi.studysystem.domain.student.StudentGraphRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

/**
 * {@link StudentGraphRepository} on Neo4j: {@code (:Student)-[:TOOK]->(:Course)} and
 * {@code (:Student)-[:ENROLLED_IN]->(:Program)-[:INCLUDES]->(:Course)-[:REQUIRES]->(:Course)}.
 *
 * <p>Same rules as {@link Neo4jCourseGraphRepository}: constant Cypher, every outside value a {@code $parameter},
 * and every query goes through {@link Neo4jService} (timed, logged, shown in the query inspector).
 */
@Repository
public class Neo4jStudentGraphRepository implements StudentGraphRepository {

    /** Shared neighbours: students reached through the courses this student took, ranked by how many they share. */
    static final String CLASSMATES = """
            MATCH (s:Student {id: $id})-[:TOOK]->(c:Course)<-[:TOOK]-(o:Student)
            WHERE o <> s
            RETURN o.id AS studentId, o.name AS name, count(DISTINCT c) AS sharedCourses
            ORDER BY sharedCourses DESC, name
            LIMIT $limit""";

    /**
     * Eligibility (negation twice): courses of the student's program with no TOOK edge yet, and no REQUIRES edge
     * to a course the student has not passed.
     */
    static final String ELIGIBLE = """
            MATCH (s:Student {id: $id})-[:ENROLLED_IN]->(p:Program)-[inc:INCLUDES]->(c:Course)
            WHERE NOT EXISTS { (s)-[:TOOK]->(c) }
              AND NOT EXISTS {
                  (c)-[:REQUIRES]->(r:Course)
                  WHERE NOT EXISTS { (s)-[:TOOK {status: 'passed'}]->(r) } }
            RETURN c.id AS courseId, c.name AS title, inc.type AS type, inc.studyYear AS studyYear
            ORDER BY studyYear, type, title""";

    private final Neo4jService neo4j;

    public Neo4jStudentGraphRepository(Neo4jService neo4j) {
        this.neo4j = neo4j;
    }

    @Override
    public List<Classmate> classmates(String studentId, int limit) {
        return neo4j.query(CLASSMATES, Map.of("id", studentId, "limit", limit)).stream()
                .map(r -> new Classmate(
                        (String) r.get("studentId"),
                        (String) r.get("name"),
                        ((Number) r.get("sharedCourses")).intValue()))
                .toList();
    }

    @Override
    public List<EligibleCourse> eligibleCourses(String studentId) {
        return neo4j.query(ELIGIBLE, Map.of("id", studentId)).stream()
                .map(r -> new EligibleCourse(
                        (String) r.get("courseId"),
                        (String) r.get("title"),
                        (String) r.get("type"),
                        r.get("studyYear") instanceof Number n ? n.intValue() : null))
                .toList();
    }
}
