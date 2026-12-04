package ch.usi.studysystem.domain.program;

/**
 * One course of a program's curriculum: how the program includes it ({@code compulsory} / {@code elective},
 * in which study year) plus the course facts the curriculum table shows.
 */
public record ProgramCourse(
        String courseId,
        String title,
        String type,
        Integer studyYear,
        String semester,
        Double ects,
        String language) {
}
