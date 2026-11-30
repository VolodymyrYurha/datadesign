package ch.usi.studysystem.domain.program;

import java.util.List;

/**
 * How a program connects to courses, professors and other programs, answered by the graph
 * (like an {@code IProgramGraph} in .NET). Implemented on Neo4j by {@code dal/neo4j/Neo4jProgramGraphRepository}.
 */
public interface ProgramGraphRepository {

    /** Every REQUIRES edge that starts at a course of the program, and whether its target is in the program too. */
    List<ProgramPrerequisite> prerequisites(String programId);

    /** Everyone who teaches a course of the program, most courses first. */
    List<ProgramProfessor> professors(String programId);

    /** Other programs that share courses with this one, most shared first. */
    List<ProgramOverlap> overlaps(String programId);

    /**
     * One prerequisite edge: {@code courseId} requires {@code requiresId}. {@code inProgram} is false when the
     * required course is not part of the program (the student has to take it from another program).
     */
    record ProgramPrerequisite(String courseId, String title, String requiresId, String requiresTitle, boolean inProgram) {
    }

    /** A professor teaching {@code courses} of the program's courses, with the roles they have there. */
    record ProgramProfessor(String professorId, String name, int courses, List<String> roles) {
    }

    /** Another program and how many courses it shares with this one. */
    record ProgramOverlap(String programId, String name, int sharedCourses) {
    }
}
