package ch.usi.studysystem.domain.program;

/**
 * A study program of the faculty, e.g. "Master of Science in Artificial Intelligence".
 *
 * <p>The counts are computed by the list query ({@code $size} of the embedded course list and a {@code $lookup}
 * count into {@code students}). {@code description} is only filled on the details query; in lists it is null.
 *
 * @param courseCount     courses in the program
 * @param compulsoryCount of which compulsory
 * @param electiveCount   of which elective
 * @param studentCount    students enrolled in the program (active and graduated)
 */
public record Program(
        String id,
        String name,
        String level,
        Integer ects,
        Integer durationSemesters,
        String language,
        String description,
        Integer courseCount,
        Integer compulsoryCount,
        Integer electiveCount,
        Long studentCount) {
}
