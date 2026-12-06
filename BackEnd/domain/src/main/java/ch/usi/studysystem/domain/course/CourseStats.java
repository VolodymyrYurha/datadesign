package ch.usi.studysystem.domain.course;

import java.util.List;

/**
 * How students did in a course, computed from the {@code students} collection (each student embeds the
 * courses they took). {@code averageGrade} is over graded attempts only (passed + failed), null if none.
 */
public record CourseStats(
        long students,
        long passed,
        long failed,
        long enrolled,
        Double averageGrade,
        List<GradeCount> grades) {

    /**
     * How many students got exactly this grade (Swiss 1 to 6 scale, 4 is the lowest pass). Only grades that
     * occur are listed, sorted ascending; the chart fills the gaps with 0.
     */
    public record GradeCount(double grade, long count) {
    }

    public static CourseStats empty() {
        return new CourseStats(0, 0, 0, 0, null, List.of());
    }
}
