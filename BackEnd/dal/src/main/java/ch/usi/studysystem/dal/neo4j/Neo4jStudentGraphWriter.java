package ch.usi.studysystem.dal.neo4j;

import ch.usi.studysystem.domain.db.Neo4jService;
import ch.usi.studysystem.domain.student.StudentGraphWriter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

/**
 * {@link StudentGraphWriter} on Neo4j. Constant Cypher, every outside value a {@code $parameter}; each call is one
 * write transaction (the driver retries transient errors, like an EF Core execution strategy). Writes use
 * {@code MERGE} / {@code SET} by key, so running one twice gives the same graph.
 *
 * <p>Write queries end with {@code RETURN count(...) AS n}: 0 means a node they need is missing.
 */
@Repository
public class Neo4jStudentGraphWriter implements StudentGraphWriter {

    static final String CREATE_STUDENT = """
            MATCH (p:Program {id: $programId})
            MERGE (s:Student {id: $id}) SET s.name = $name
            MERGE (s)-[e:ENROLLED_IN]->(p) SET e.startYear = $startYear, e.status = 'active'
            RETURN count(s) AS n""";

    static final String RENAME_STUDENT = """
            MATCH (s:Student {id: $id}) SET s.name = $name
            RETURN count(s) AS n""";

    static final String DELETE_STUDENT = """
            MATCH (s:Student {id: $id}) DETACH DELETE s""";

    /** One TOOK edge per student and course (no retakes), so MERGE on the pair and set the semester. */
    static final String ADD_TOOK = """
            MATCH (s:Student {id: $studentId}), (c:Course {id: $courseId})
            MERGE (s)-[t:TOOK]->(c)
            SET t.semester = $semester, t.status = 'enrolled', t.grade = null
            RETURN count(t) AS n""";

    static final String REMOVE_TOOK = """
            MATCH (:Student {id: $studentId})-[t:TOOK]->(:Course {id: $courseId})
            DELETE t""";

    static final String SET_TOOK_RESULT = """
            MATCH (:Student {id: $studentId})-[t:TOOK]->(:Course {id: $courseId})
            SET t.status = $status, t.grade = $grade
            RETURN count(t) AS n""";

    static final String IN_PROGRAM = """
            MATCH (:Student {id: $studentId})-[:ENROLLED_IN]->(:Program)-[:INCLUDES]->(c:Course {id: $courseId})
            RETURN count(c) AS n""";

    /** Direct prerequisites of the course without a passed TOOK edge from the student. */
    static final String MISSING_PREREQUISITES = """
            MATCH (c:Course {id: $courseId})-[:REQUIRES]->(pre:Course)
            WHERE NOT EXISTS { MATCH (:Student {id: $studentId})-[:TOOK {status: 'passed'}]->(pre) }
            RETURN pre.id AS courseId, pre.name AS title
            ORDER BY title""";

    private final Neo4jService neo4j;

    public Neo4jStudentGraphWriter(Neo4jService neo4j) {
        this.neo4j = neo4j;
    }

    @Override
    public boolean createStudent(String id, String name, String programId, int startYear) {
        return changed(neo4j.write("insertStudentNode", CREATE_STUDENT,
                Map.of("id", id, "name", name, "programId", programId, "startYear", startYear)));
    }

    @Override
    public boolean renameStudent(String id, String name) {
        return changed(neo4j.write("renameStudentNode", RENAME_STUDENT, Map.of("id", id, "name", name)));
    }

    @Override
    public void deleteStudent(String id) {
        neo4j.write("deleteStudentNode", DELETE_STUDENT, Map.of("id", id));
    }

    @Override
    public boolean addTook(String studentId, String courseId, String semester) {
        Map<String, Object> params = took(studentId, courseId);
        params.put("semester", semester);
        return changed(neo4j.write("mergeTook", ADD_TOOK, params));
    }

    @Override
    public void removeTook(String studentId, String courseId) {
        neo4j.write("deleteTook", REMOVE_TOOK, took(studentId, courseId));
    }

    @Override
    public boolean setTookResult(String studentId, String courseId, String status, Double grade) {
        Map<String, Object> params = took(studentId, courseId);
        params.put("status", status);
        params.put("grade", grade); // may be null (back to "enrolled" in a compensation), so no Map.of
        return changed(neo4j.write("setTookGrade", SET_TOOK_RESULT, params));
    }

    @Override
    public boolean courseInProgram(String studentId, String courseId) {
        return changed(neo4j.query(IN_PROGRAM, Map.of("studentId", studentId, "courseId", courseId)));
    }

    @Override
    public List<MissingPrerequisite> missingPrerequisites(String studentId, String courseId) {
        return neo4j.query(MISSING_PREREQUISITES, Map.of("studentId", studentId, "courseId", courseId)).stream()
                .map(r -> new MissingPrerequisite((String) r.get("courseId"), (String) r.get("title")))
                .toList();
    }

    private static Map<String, Object> took(String studentId, String courseId) {
        Map<String, Object> params = new HashMap<>();
        params.put("studentId", studentId);
        params.put("courseId", courseId);
        return params;
    }

    /** {@code RETURN count(...) AS n} came back with n > 0. */
    static boolean changed(List<Map<String, Object>> rows) {
        return !rows.isEmpty() && rows.getFirst().get("n") instanceof Number n && n.longValue() > 0;
    }
}
