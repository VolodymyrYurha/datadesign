package ch.usi.studysystem.domain.student;

import java.util.List;

/**
 * Admin writes on the student part of the graph: {@code (:Student)-[:ENROLLED_IN]->(:Program)} and
 * {@code (:Student)-[:TOOK]->(:Course)}, plus the graph checks an enrolment needs. Implemented on Neo4j by
 * {@code dal/neo4j/Neo4jStudentGraphWriter}. Every write is idempotent ({@code MERGE} / {@code SET} by key),
 * so a retry is safe.
 *
 * <p>Write methods return false when a node they need is missing (e.g. no {@code Program} node), which means the
 * two stores drifted apart; the caller then rolls back its Mongo step.
 */
public interface StudentGraphWriter {

    /** {@code MERGE} the student node and its {@code ENROLLED_IN} edge to the program. */
    boolean createStudent(String id, String name, String programId, int startYear);

    /** Updates the name on the student node. */
    boolean renameStudent(String id, String name);

    /** {@code DETACH DELETE} the student node with all its edges. Missing node is fine (idempotent). */
    void deleteStudent(String id);

    /** {@code MERGE} the {@code TOOK} edge with the semester, status {@code enrolled} and no grade. */
    boolean addTook(String studentId, String courseId, String semester);

    /** Deletes the {@code TOOK} edge. Missing edge is fine (idempotent). */
    void removeTook(String studentId, String courseId);

    /** Sets status and grade on the {@code TOOK} edge. */
    boolean setTookResult(String studentId, String courseId, String status, Double grade);

    // ---------- checks before an enrolment ----------

    /** True when the student's program {@code INCLUDES} the course. */
    boolean courseInProgram(String studentId, String courseId);

    /** The courses the course {@code REQUIRES} that the student has not passed yet (empty = may enrol). */
    List<MissingPrerequisite> missingPrerequisites(String studentId, String courseId);

    record MissingPrerequisite(String courseId, String title) {
    }
}
