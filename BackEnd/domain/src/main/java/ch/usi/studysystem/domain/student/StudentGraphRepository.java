package ch.usi.studysystem.domain.student;

import java.util.List;

/**
 * How a student connects to courses and other students, answered by the graph
 * (like an {@code IStudentGraph} in .NET). Implemented on Neo4j by {@code dal/neo4j/Neo4jStudentGraphRepository}.
 */
public interface StudentGraphRepository {

    /** Students who took the most courses in common with this one (Student-TOOK->Course<-TOOK-Student). */
    List<Classmate> classmates(String studentId, int limit);

    /**
     * Courses of the student's program that they have not taken yet and whose prerequisites they have all
     * passed: what they could register for next.
     */
    List<EligibleCourse> eligibleCourses(String studentId);

    /** Another student and how many courses they took in common with this one. */
    record Classmate(String studentId, String name, int sharedCourses) {
    }

    /** A course the student may take next, with how the program includes it. */
    record EligibleCourse(String courseId, String title, String type, Integer studyYear) {
    }
}
