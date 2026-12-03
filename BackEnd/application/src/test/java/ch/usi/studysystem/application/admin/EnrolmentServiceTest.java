package ch.usi.studysystem.application.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.application.common.ApplicationException;
import ch.usi.studysystem.application.common.CrossStoreWriteException;
import ch.usi.studysystem.domain.course.Course;
import ch.usi.studysystem.domain.course.CourseRepository;
import ch.usi.studysystem.domain.student.StudentGraphWriter;
import ch.usi.studysystem.domain.student.StudentGraphWriter.MissingPrerequisite;
import ch.usi.studysystem.domain.student.StudentRecord;
import ch.usi.studysystem.domain.student.StudentRecord.CourseEntry;
import ch.usi.studysystem.domain.student.StudentRecord.Membership;
import ch.usi.studysystem.domain.student.StudentWriteRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The saga of features 4 to 6, with both stores mocked (Mockito {@code verify} is Moq's {@code Verify}). */
class EnrolmentServiceTest {

    private final StudentWriteRepository students = mock(StudentWriteRepository.class);
    private final StudentGraphWriter graph = mock(StudentGraphWriter.class);
    private final CourseRepository courses = mock(CourseRepository.class);
    private final EnrolmentService service = new EnrolmentService(students, graph, courses);

    private static final String S = "student:1";
    private static final String C = "course:9";
    private static final Course DB = new Course(C, "Databases", "fall", 6.0, "en", null, null, null, null,
            List.of(), List.of(), List.of());

    private static StudentRecord student(String status, CourseEntry... courses) {
        return new StudentRecord(S, "Ada", "Lovelace", "ada@student.example", "24-911-111", 2024,
                new Membership("program:54", "Informatics", 2024, status), List.of(courses));
    }

    private void readyToEnrol() {
        when(students.find(S)).thenReturn(Optional.of(student("active")));
        when(courses.findById(C)).thenReturn(Optional.of(DB));
        when(graph.courseInProgram(S, C)).thenReturn(true);
        when(graph.missingPrerequisites(S, C)).thenReturn(List.of());
        when(students.addCourse(any(), any())).thenReturn(true);
    }

    @Test
    void enrolWritesMongoThenNeo4j() {
        readyToEnrol();
        when(graph.addTook(S, C, "2026-fall")).thenReturn(true);

        CourseEntry e = service.enrol(S, C, "2026-fall");

        assertThat(e).isEqualTo(new CourseEntry(C, "Databases", 6.0, "2026-fall", "enrolled", null));
        verify(students).addCourse(S, e);
        verify(graph).addTook(S, C, "2026-fall");
        verify(students, never()).removeCourse(anyString(), anyString(), anyString());
    }

    @Test
    void enrolRollsBackMongoWhenNeo4jFails() {
        readyToEnrol();
        when(graph.addTook(S, C, "2026-fall")).thenThrow(new IllegalStateException("neo4j down"));

        assertThatThrownBy(() -> service.enrol(S, C, "2026-fall"))
                .isInstanceOfSatisfying(CrossStoreWriteException.class, ex -> assertThat(ex.compensated()).isTrue());
        verify(students).removeCourse(S, C, "enrolled");
    }

    @Test
    void missingPrerequisitesStopBeforeAnyWrite() {
        readyToEnrol();
        List<MissingPrerequisite> missing = List.of(new MissingPrerequisite("course:1", "Programming Fundamentals 1"));
        when(graph.missingPrerequisites(S, C)).thenReturn(missing);

        assertThatThrownBy(() -> service.enrol(S, C, "2026-fall"))
                .isInstanceOfSatisfying(ApplicationException.Conflict.class, ex -> {
                    assertThat(ex.code()).isEqualTo("PREREQUISITES_MISSING");
                    assertThat(ex.details()).isEqualTo(missing);
                });
        verify(students, never()).addCourse(any(), any());
    }

    @Test
    void enrolChecksProgramTermAndExistingEntries() {
        readyToEnrol();
        when(graph.courseInProgram(S, C)).thenReturn(false);
        assertThatThrownBy(() -> service.enrol(S, C, "2026-fall")).hasMessageContaining("not part of");

        assertThatThrownBy(() -> service.enrol(S, C, "2027-spring"))
                .isInstanceOfSatisfying(ApplicationException.Invalid.class, ex -> assertThat(ex.code()).isEqualTo("WRONG_TERM"));

        when(students.find(S)).thenReturn(Optional.of(student("active",
                new CourseEntry(C, "Databases", 6.0, "2025-fall", "passed", 5.0))));
        assertThatThrownBy(() -> service.enrol(S, C, "2026-fall"))
                .isInstanceOfSatisfying(ApplicationException.Conflict.class, ex -> assertThat(ex.code()).isEqualTo("ALREADY_PASSED"));

        when(students.find(S)).thenReturn(Optional.of(student("graduated")));
        assertThatThrownBy(() -> service.enrol(S, C, "2026-fall"))
                .isInstanceOfSatisfying(ApplicationException.Conflict.class, ex -> assertThat(ex.code()).isEqualTo("STUDENT_NOT_ACTIVE"));
    }

    @Test
    void aFailedCourseCannotBeTakenAgain() {
        readyToEnrol();
        when(students.find(S)).thenReturn(Optional.of(student("active",
                new CourseEntry(C, "Databases", 6.0, "2025-fall", "failed", 3.0))));

        assertThatThrownBy(() -> service.enrol(S, C, "2026-fall"))
                .isInstanceOfSatisfying(ApplicationException.Conflict.class, ex -> assertThat(ex.code()).isEqualTo("ALREADY_FAILED"));
        verify(students, never()).addCourse(any(), any());
    }

    @Test
    void gradeSetsStatusAndRollsBackToThePreviousResult() {
        CourseEntry running = new CourseEntry(C, "Databases", 6.0, "2026-fall", "enrolled", null);
        when(students.find(S)).thenReturn(Optional.of(student("active", running)));
        when(students.setResult(any(), any(), any(), any())).thenReturn(true);
        when(graph.setTookResult(S, C, "passed", 4.75)).thenReturn(false); // TOOK edge missing in Neo4j

        assertThatThrownBy(() -> service.recordGrade(S, C, 4.75)).isInstanceOf(CrossStoreWriteException.class);
        verify(students).setResult(S, C, "passed", 4.75);
        verify(students).setResult(S, C, "enrolled", null); // compensation
    }

    @Test
    void gradeBelowFourFails() {
        CourseEntry running = new CourseEntry(C, "Databases", 6.0, "2026-fall", "enrolled", null);
        when(students.find(S)).thenReturn(Optional.of(student("active", running)));
        when(students.setResult(any(), any(), any(), any())).thenReturn(true);
        when(graph.setTookResult(any(), any(), any(), any())).thenReturn(true);

        assertThat(service.recordGrade(S, C, 3.5)).isEqualTo(running.withResult("failed", 3.5));
    }

    @Test
    void gradeMustBeOnTheSwissScale() {
        for (double bad : new double[] {0.75, 6.25, 4.1}) {
            assertThatThrownBy(() -> EnrolmentService.checkGrade(bad)).isInstanceOf(ApplicationException.Invalid.class);
        }
        EnrolmentService.checkGrade(4.25);
        EnrolmentService.checkGrade(1.0);
        EnrolmentService.checkGrade(6.0);
    }

    @Test
    void unenrolOnlyRemovesRunningEnrolments() {
        CourseEntry passed = new CourseEntry(C, "Databases", 6.0, "2025-fall", "passed", 5.0);
        when(students.find(S)).thenReturn(Optional.of(student("active", passed)));

        assertThatThrownBy(() -> service.unenrol(S, C))
                .isInstanceOfSatisfying(ApplicationException.Conflict.class, ex -> assertThat(ex.code()).isEqualTo("NOT_ENROLLED"));
        verify(students, never()).removeCourse(any(), any(), any());
    }

    @Test
    void unenrolPutsTheEntryBackWhenNeo4jFails() {
        CourseEntry running = new CourseEntry(C, "Databases", 6.0, "2026-fall", "enrolled", null);
        when(students.find(S)).thenReturn(Optional.of(student("active", running)));
        when(students.removeCourse(S, C, "enrolled")).thenReturn(true);
        org.mockito.Mockito.doThrow(new IllegalStateException("neo4j down")).when(graph).removeTook(S, C);

        assertThatThrownBy(() -> service.unenrol(S, C)).isInstanceOf(CrossStoreWriteException.class);
        verify(students).addCourse(S, running);
    }

    @Test
    void semesterLabelIsChecked() {
        assertThat(EnrolmentService.term("2026-fall")).isEqualTo("fall");
        assertThatThrownBy(() -> EnrolmentService.term("fall-2026")).isInstanceOf(ApplicationException.Invalid.class);
        assertThatThrownBy(() -> EnrolmentService.term(null)).isInstanceOf(ApplicationException.Invalid.class);
    }
}
