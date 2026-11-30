package ch.usi.studysystem.domain.course;

import java.util.List;

/**
 * A course with everything MongoDB keeps about it: the texts plus small summaries of the professors who
 * teach it, the programs that include it and its direct prerequisites (embedded id + name).
 * The full prerequisite chain (direct and indirect) comes from Neo4j, see {@link CourseGraphRepository}.
 */
public record Course(
        String id,
        String title,
        String semester,
        Double ects,
        String language,
        String description,
        String objectives,
        String examInfo,
        String url,
        List<Teacher> professors,
        List<ProgramLink> programs,
        List<CourseRef> prerequisites) {

    /**
     * A professor teaching the course, with their role ({@code director} / {@code assistant}).
     * {@code position} (e.g. "Full Professor") is only filled on the details query, which joins the professors
     * collection ({@code $lookup}); in lists it is null.
     */
    public record Teacher(String professorId, String name, String role, String position) {
    }

    /**
     * A program that includes the course: {@code compulsory} or {@code elective}, in which study year.
     * {@code level} ({@code bachelor} / {@code master}) is only filled on the details query, which joins the
     * programs collection ({@code $lookup}); in lists it is null.
     */
    public record ProgramLink(String programId, String name, String level, String type, Integer studyYear) {
    }

    /** Another course by id and title. */
    public record CourseRef(String courseId, String title) {
    }
}
