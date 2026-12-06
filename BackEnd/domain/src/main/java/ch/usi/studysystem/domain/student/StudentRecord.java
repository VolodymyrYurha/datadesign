package ch.usi.studysystem.domain.student;

import java.util.List;
import java.util.Optional;

/** A student document exactly as stored in MongoDB (no computed figures), used by the admin write endpoints. */
public record StudentRecord(
        String id,
        String firstName,
        String lastName,
        String email,
        String matriculationNumber,
        Integer startYear,
        Membership program,
        List<CourseEntry> courses) {

    public String fullName() {
        return firstName + " " + lastName;
    }

    /** The student's entry for a course, if any (a student takes each course at most once). */
    public Optional<CourseEntry> course(String courseId) {
        return courses.stream()
                .filter(c -> c.courseId().equals(courseId))
                .findFirst();
    }

    /** The embedded program: {@code status} is {@code active} or {@code graduated}. */
    public record Membership(String programId, String name, Integer startYear, String status) {
    }

    /**
     * One embedded course entry. {@code status}: {@code enrolled}, {@code passed} or {@code failed};
     * {@code grade} is null while enrolled.
     */
    public record CourseEntry(String courseId, String title, Double ects, String semester, String status,
                              Double grade) {

        public CourseEntry withResult(String newStatus, Double newGrade) {
            return new CourseEntry(courseId, title, ects, semester, newStatus, newGrade);
        }
    }
}
