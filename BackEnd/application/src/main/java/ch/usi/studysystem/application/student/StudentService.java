package ch.usi.studysystem.application.student;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.student.Student;
import ch.usi.studysystem.domain.student.StudentFilter;
import ch.usi.studysystem.domain.student.StudentGraphRepository;
import ch.usi.studysystem.domain.student.StudentRepository;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Use cases around students. Records, transcript and per-semester results come from MongoDB
 * ({@link StudentRepository}); classmates and "what can I take next" from Neo4j ({@link StudentGraphRepository}).
 */
@Service
public class StudentService {

    static final int MAX_QUERY_LENGTH = 100;
    static final int CLASSMATES = 10;
    static final Set<String> STATUSES = Set.of("active", "graduated");

    private final StudentRepository students;
    private final StudentGraphRepository graph;

    public StudentService(StudentRepository students, StudentGraphRepository graph) {
        this.students = students;
        this.graph = graph;
    }

    /** Cleans the filter (trims, caps the text, drops unknown statuses) and loads one page. */
    public Page<Student> list(StudentFilter filter, PageRequest page, SortRequest sort) {
        return students.search(clean(filter), page, sort);
    }

    static StudentFilter clean(StudentFilter f) {
        String q = blankToNull(f.q());
        if (q != null && q.length() > MAX_QUERY_LENGTH) {
            q = q.substring(0, MAX_QUERY_LENGTH);
        }
        String status = blankToNull(f.status());
        status = status == null ? null : status.toLowerCase(Locale.ROOT);
        if (status != null && !STATUSES.contains(status)) {
            status = null;
        }
        return new StudentFilter(q, blankToNull(f.programId()), status);
    }

    /** The student page: record, transcript and semester results from MongoDB, classmates and next courses from Neo4j. */
    public Optional<StudentDetails> details(String id) {
        return students.findById(id).map(student -> new StudentDetails(
                student,
                students.transcript(id),
                students.semesters(id),
                graph.classmates(id, CLASSMATES),
                graph.eligibleCourses(id)));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
