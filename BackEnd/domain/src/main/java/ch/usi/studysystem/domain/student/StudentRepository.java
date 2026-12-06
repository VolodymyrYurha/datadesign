package ch.usi.studysystem.domain.student;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import java.util.List;
import java.util.Optional;

/**
 * Student records (like an {@code IStudentRepository} in .NET). Implemented on MongoDB by
 * {@code dal/mongo/MongoStudentRepository}.
 */
public interface StudentRepository {

    /**
     * One page of students with their ECTS and average. Sort fields: {@code name} (default), {@code matriculation},
     * {@code program}, {@code start}, {@code ects}, {@code average}, {@code courses}.
     */
    Page<Student> search(StudentFilter filter, PageRequest page, SortRequest sort);

    /** One student with the same computed figures as in the list. */
    Optional<Student> findById(String id);

    /** The transcript: every course entry of the student, oldest semester first. */
    List<TranscriptEntry> transcript(String id);

    /** Results per semester: courses, ECTS passed and average grade, oldest first. */
    List<SemesterSummary> semesters(String id);

    /** One line of the transcript. {@code grade} is null while the course is still running. */
    record TranscriptEntry(String courseId, String title, Double ects, String semester, String status, Double grade) {
    }

    /** What one semester looked like, e.g. {@code 2025-fall}: courses, ECTS gained and the mean grade. */
    record SemesterSummary(String semester, int courses, double ectsPassed, Double averageGrade) {
    }
}
