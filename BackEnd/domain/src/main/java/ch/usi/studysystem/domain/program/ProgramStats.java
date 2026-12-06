package ch.usi.studysystem.domain.program;

import ch.usi.studysystem.domain.course.CourseStats.GradeCount;
import java.util.List;

/**
 * How the students of a program are doing, aggregated from the {@code students} collection (each student embeds
 * their program and the courses they took).
 *
 * @param students     students enrolled in the program
 * @param active       of which still studying
 * @param graduated    of which graduated
 * @param passed       passed course attempts, over all the program's students
 * @param failed       failed course attempts
 * @param averageGrade over graded attempts (passed + failed), null if none
 * @param grades       how many attempts got each exact grade, ascending (same shape as a course's chart)
 * @param cohorts      students per start year, ascending
 */
public record ProgramStats(
        long students,
        long active,
        long graduated,
        long passed,
        long failed,
        Double averageGrade,
        List<GradeCount> grades,
        List<Cohort> cohorts) {

    /** Students who started in {@code startYear}. */
    public record Cohort(int startYear, long students) {
    }

    public static ProgramStats empty() {
        return new ProgramStats(0, 0, 0, 0, 0, null, List.of(), List.of());
    }
}
