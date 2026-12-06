package ch.usi.studysystem.application.admin;

import ch.usi.studysystem.application.common.ApplicationException;
import ch.usi.studysystem.application.common.CrossStore;
import ch.usi.studysystem.domain.course.Course;
import ch.usi.studysystem.domain.course.CourseRepository;
import ch.usi.studysystem.domain.student.StudentGraphWriter;
import ch.usi.studysystem.domain.student.StudentGraphWriter.MissingPrerequisite;
import ch.usi.studysystem.domain.student.StudentRecord;
import ch.usi.studysystem.domain.student.StudentRecord.CourseEntry;
import ch.usi.studysystem.domain.student.StudentWriteRepository;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Admin use cases on a student's courses: enrol (feature 4), unenrol (5) and record a grade (6).
 *
 * <p>The enrolment shows the polyglot split best: the rules that are about relationships (is the course in the
 * program, are its prerequisites passed) are asked to Neo4j, the record is written to MongoDB, and then the
 * {@code TOOK} edge to Neo4j, with a compensation if that last step fails.
 */
@Service
public class EnrolmentService {

    public static final String ENROLLED = "enrolled";
    public static final String PASSED = "passed";
    public static final String FAILED = "failed";
    static final double PASS_MARK = 4.0;
    /** e.g. 2026-fall, 2027-spring. */
    static final Pattern SEMESTER = Pattern.compile("^(\\d{4})-(fall|spring)$");

    private final StudentWriteRepository students;
    private final StudentGraphWriter graph;
    private final CourseRepository courses;

    public EnrolmentService(StudentWriteRepository students, StudentGraphWriter graph, CourseRepository courses) {
        this.students = students;
        this.graph = graph;
        this.courses = courses;
    }

    // ---------- 4. enrol ----------

    public CourseEntry enrol(String studentId, String courseId, String semester) {
        String term = term(semester);
        StudentRecord student = student(studentId);
        if (student.program() == null || !"active".equals(student.program().status())) {
            throw new ApplicationException.Conflict("STUDENT_NOT_ACTIVE",
                    "Only active students can enrol; " + studentId + " is "
                            + (student.program() == null ? "in no program" : student.program().status()));
        }
        Course course = courses.findById(courseId)
                .orElseThrow(() -> new ApplicationException.NotFound("No course " + courseId));
        if (course.semester() != null && !course.semester().equals(term)) {
            throw new ApplicationException.Invalid("WRONG_TERM",
                    course.title() + " is taught in " + course.semester() + ", not in " + term);
        }
        // A student takes each course once (no retakes): any existing entry blocks a new enrolment.
        student.course(courseId).ifPresent(e -> {
            throw new ApplicationException.Conflict("ALREADY_" + e.status().toUpperCase(java.util.Locale.ROOT),
                    studentId + " already has " + course.title() + " (" + e.status() + ", " + e.semester() + ")");
        });
        // Graph rules: the relationships decide.
        if (!graph.courseInProgram(studentId, courseId)) {
            throw new ApplicationException.Conflict("NOT_IN_PROGRAM",
                    course.title() + " is not part of " + student.program().name());
        }
        List<MissingPrerequisite> missing = graph.missingPrerequisites(studentId, courseId);
        if (!missing.isEmpty()) {
            throw new ApplicationException.Conflict("PREREQUISITES_MISSING",
                    "Pass first: " + String.join(", ", missing.stream().map(MissingPrerequisite::title).toList()),
                    missing);
        }

        CourseEntry entry = new CourseEntry(courseId, course.title(), course.ects(), semester, ENROLLED, null);
        if (!students.addCourse(studentId, entry)) { // the guard in the filter lost a race
            throw new ApplicationException.Conflict("ALREADY_ENROLLED", studentId + " was enrolled in the meantime");
        }
        CrossStore.graphStep("enrolCourse",
                () -> graph.addTook(studentId, courseId, semester),
                () -> students.removeCourse(studentId, courseId, ENROLLED));
        return entry;
    }

    // ---------- 5. unenrol ----------

    /** Removes a running enrolment. A graded result is history and stays; change it with the grade endpoint. */
    public void unenrol(String studentId, String courseId) {
        CourseEntry entry = entry(student(studentId), courseId);
        if (!ENROLLED.equals(entry.status())) {
            throw new ApplicationException.Conflict("NOT_ENROLLED",
                    courseId + " is " + entry.status() + " for " + studentId
                            + "; only running enrolments can be removed");
        }
        if (!students.removeCourse(studentId, courseId, ENROLLED)) {
            throw new ApplicationException.Conflict("NOT_ENROLLED", "The enrolment changed in the meantime");
        }
        CrossStore.graphStep("unenrolCourse",
                () -> {
                    graph.removeTook(studentId, courseId);
                    return true;
                },
                () -> students.addCourse(studentId, entry));
    }

    // ---------- 6. record a grade ----------

    /** Sets the grade; the status follows from it (passed from 4.0, failed below). Also corrects an earlier grade. */
    public CourseEntry recordGrade(String studentId, String courseId, Double grade) {
        checkGrade(grade);
        CourseEntry old = entry(student(studentId), courseId);
        String status = grade >= PASS_MARK ? PASSED : FAILED;
        if (!students.setResult(studentId, courseId, status, grade)) {
            throw new ApplicationException.NotFound("The entry was removed in the meantime");
        }
        CrossStore.graphStep("recordGrade",
                () -> graph.setTookResult(studentId, courseId, status, grade),
                () -> students.setResult(studentId, courseId, old.status(), old.grade()));
        return old.withResult(status, grade);
    }

    /** Swiss scale: 1.0 to 6.0 in steps of 0.25. */
    static void checkGrade(Double grade) {
        if (grade == null || grade < 1.0 || grade > 6.0 || Math.abs(grade * 4 - Math.rint(grade * 4)) > 1e-9) {
            throw new ApplicationException.Invalid("VALIDATION_ERROR",
                    "grade: 1.0 to 6.0 in steps of 0.25 (Swiss scale)");
        }
    }

    /** Checks the semester label and returns its term ({@code fall} / {@code spring}). */
    static String term(String semester) {
        Matcher m = semester == null ? null : SEMESTER.matcher(semester);
        if (m == null || !m.matches()) {
            throw new ApplicationException.Invalid("VALIDATION_ERROR", "semester: like 2026-fall or 2027-spring");
        }
        return m.group(2);
    }

    private StudentRecord student(String id) {
        return students.find(id).orElseThrow(() -> new ApplicationException.NotFound("No student " + id));
    }

    private static CourseEntry entry(StudentRecord student, String courseId) {
        return student.course(courseId).orElseThrow(() -> new ApplicationException.NotFound(
                student.id() + " is not enrolled in " + courseId));
    }
}
