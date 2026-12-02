package ch.usi.studysystem.domain.student;

/**
 * A (generated) student of the faculty. The study figures are computed by the query from the embedded course
 * list ({@code $filter} / {@code $sum} / {@code $avg}), they are not stored.
 *
 * @param programId      the one program the student is enrolled in
 * @param programStatus  {@code active} or {@code graduated}
 * @param programLevel   {@code bachelor} or {@code master} (from the same {@code $lookup})
 * @param programEcts    ECTS the program requires (from a {@code $lookup} into {@code programs}), for the progress bar
 * @param ectsPassed     ECTS of the passed courses
 * @param ectsEnrolled   ECTS of the courses taken right now
 * @param averageGrade   mean of all graded attempts (passed and failed, Swiss 1-6), null if there are none
 * @param coursesTaken   all course entries (passed, failed, enrolled)
 * @param coursesPassed  of which passed
 * @param coursesFailed  of which failed
 */
public record Student(
        String id,
        String firstName,
        String lastName,
        String email,
        String matriculationNumber,
        Integer startYear,
        String programId,
        String programName,
        String programStatus,
        String programLevel,
        Integer programEcts,
        Double ectsPassed,
        Double ectsEnrolled,
        Double averageGrade,
        Integer coursesTaken,
        Integer coursesPassed,
        Integer coursesFailed) {

    public String fullName() {
        return (firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName);
    }
}
