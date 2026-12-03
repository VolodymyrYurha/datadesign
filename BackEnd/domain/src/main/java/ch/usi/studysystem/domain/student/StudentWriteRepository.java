package ch.usi.studysystem.domain.student;

import ch.usi.studysystem.domain.student.StudentRecord.CourseEntry;
import java.util.Map;
import java.util.Optional;

/**
 * Admin writes on the {@code students} collection (MongoDB, the source of truth). Every method is one atomic
 * single-document operation, so no multi-document transaction is needed. Implemented by
 * {@code dal/mongo/MongoStudentWriteRepository}.
 */
public interface StudentWriteRepository {

    /** The stored document, or empty. */
    Optional<StudentRecord> find(String id);

    /** Highest {@code n} of the existing {@code student:<n>} ids, 0 when there are none. */
    long maxStudentNumber();

    /** True when another student (not {@code exceptId}, which may be null) already uses this email. */
    boolean emailTaken(String email, String exceptId);

    /** Inserts a new student with no courses. Duplicate id / matriculation number throws. */
    void insert(StudentRecord student);

    /** Sets the profile fields. Returns false when the student does not exist. */
    boolean updateProfile(String id, String firstName, String lastName, String email);

    /** Deletes the student and returns the deleted document (kept for a compensation), or empty. */
    Optional<Map<String, Object>> delete(String id);

    /** Puts a deleted document back unchanged (compensation of {@link #delete}). */
    void restore(Map<String, Object> document);

    /**
     * Appends a course entry, guarded in the filter: nothing happens when the student already has an entry for the
     * course (each course is taken at most once), so two parallel requests cannot both enrol. Returns false then.
     */
    boolean addCourse(String id, CourseEntry entry);

    /** Removes the entry of {@code courseId}, only while its status is {@code status}. */
    boolean removeCourse(String id, String courseId, String status);

    /** Sets grade and status of the entry of {@code courseId} ({@code arrayFilters}). */
    boolean setResult(String id, String courseId, String status, Double grade);
}
