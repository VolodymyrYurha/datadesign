package ch.usi.studysystem.application.student;

import ch.usi.studysystem.domain.student.Student;
import ch.usi.studysystem.domain.student.StudentGraphRepository.Classmate;
import ch.usi.studysystem.domain.student.StudentGraphRepository.EligibleCourse;
import ch.usi.studysystem.domain.student.StudentRepository.SemesterSummary;
import ch.usi.studysystem.domain.student.StudentRepository.TranscriptEntry;
import java.util.List;

/**
 * Everything the student page shows, put together from both databases in one response (a view model in .NET terms):
 *
 * @param student    the record with ECTS and average, from MongoDB
 * @param transcript every course entry, from MongoDB
 * @param semesters  results per semester, aggregated in MongoDB
 * @param classmates students with the most shared courses, from Neo4j
 * @param eligible   courses the student could take next, from Neo4j
 */
public record StudentDetails(
        Student student,
        List<TranscriptEntry> transcript,
        List<SemesterSummary> semesters,
        List<Classmate> classmates,
        List<EligibleCourse> eligible) {
}
