package ch.usi.studysystem.application.student;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.student.Student;
import ch.usi.studysystem.domain.student.StudentFilter;
import ch.usi.studysystem.domain.student.StudentGraphRepository;
import ch.usi.studysystem.domain.student.StudentGraphRepository.Classmate;
import ch.usi.studysystem.domain.student.StudentRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StudentServiceTest {

    private final StudentRepository students = mock(StudentRepository.class);
    private final StudentGraphRepository graph = mock(StudentGraphRepository.class);
    private final StudentService service = new StudentService(students, graph);

    private static final Student STUDENT = new Student("student:1", "Ada", "Lovelace", "ada@student.example", "24-111-222",
            2024, "program:54", "MSc AI", "active", "master", 120, 30.0, 12.0, 5.1, 6, 5, 0);

    @Test
    void detailsCombinesMongoAndNeo4j() {
        Classmate mate = new Classmate("student:2", "Grace Hopper", 4);
        when(students.findById("student:1")).thenReturn(Optional.of(STUDENT));
        when(students.transcript("student:1")).thenReturn(List.of());
        when(students.semesters("student:1")).thenReturn(List.of());
        when(graph.classmates("student:1", StudentService.CLASSMATES)).thenReturn(List.of(mate));
        when(graph.eligibleCourses("student:1")).thenReturn(List.of());

        StudentDetails d = service.details("student:1").orElseThrow();

        assertThat(d.student()).isEqualTo(STUDENT);
        assertThat(d.classmates()).containsExactly(mate);
    }

    @Test
    void missingStudentSkipsEverythingElse() {
        when(students.findById("student:404")).thenReturn(Optional.empty());

        assertThat(service.details("student:404")).isEmpty();
        verify(students, never()).transcript(any());
        verify(graph, never()).classmates(any(), anyInt());
    }

    @Test
    void cleanDropsUnknownStatusAndBlankText() {
        assertThat(StudentService.clean(new StudentFilter("  ", " ", "retired"))).isEqualTo(StudentFilter.none());
        assertThat(StudentService.clean(new StudentFilter("x".repeat(500), "program:54", " Active ")))
                .satisfies(f -> {
                    assertThat(f.q()).hasSize(StudentService.MAX_QUERY_LENGTH);
                    assertThat(f.programId()).isEqualTo("program:54");
                    assertThat(f.status()).isEqualTo("active");
                });
    }
}
