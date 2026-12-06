package ch.usi.studysystem.application.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.application.common.ApplicationException;
import ch.usi.studysystem.application.common.CrossStoreWriteException;
import ch.usi.studysystem.domain.common.SequenceGenerator;
import ch.usi.studysystem.domain.db.DuplicateKeyException;
import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramRepository;
import ch.usi.studysystem.domain.student.StudentGraphWriter;
import ch.usi.studysystem.domain.student.StudentRecord;
import ch.usi.studysystem.domain.student.StudentRecord.Membership;
import ch.usi.studysystem.domain.student.StudentWriteRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class StudentAdminServiceTest {

    private final StudentWriteRepository students = mock(StudentWriteRepository.class);
    private final StudentGraphWriter graph = mock(StudentGraphWriter.class);
    private final ProgramRepository programs = mock(ProgramRepository.class);
    private final SequenceGenerator sequences = mock(SequenceGenerator.class);
    private final Clock dec2026 = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC);
    private final StudentAdminService service = new StudentAdminService(students, graph, programs, sequences, dec2026);

    private static final Program AI = new Program("program:54", "Artificial Intelligence", "master", 120, 4, "en",
            null, null, null, null, null);
    private static final StudentRecord ADA = new StudentRecord("student:7", "Ada", "Lovelace", "ada.lovelace@student.example",
            "24-911-111", 2024, new Membership("program:54", "Artificial Intelligence", 2024, "active"), List.of());

    @BeforeEach
    void setUp() {
        when(programs.findById("program:54")).thenReturn(Optional.of(AI));
        when(students.maxStudentNumber()).thenReturn(1042L);
        when(sequences.next("student")).thenReturn(1043L, 1044L);
        when(sequences.next("matr-2026")).thenReturn(17L, 18L);
        when(graph.createStudent(any(), any(), any(), anyInt())).thenReturn(true);
    }

    @Test
    void registerGeneratesIdsAndWritesBothStores() {
        StudentRecord s = service.register(" Anna ", "Rossi", null, "program:54", null);

        assertThat(s.id()).isEqualTo("student:1043");
        assertThat(s.matriculationNumber()).isEqualTo("26-000-017");
        assertThat(s.email()).isEqualTo("anna.rossi@student.example");
        assertThat(s.startYear()).isEqualTo(2026); // December: academic year 2026/27
        assertThat(s.program()).isEqualTo(new Membership("program:54", "Artificial Intelligence", 2026, "active"));
        verify(sequences).raiseTo("student", 1042L); // counter moved past the seeded students first
        verify(students).insert(s);
        verify(graph).createStudent("student:1043", "Anna Rossi", "program:54", 2026);
    }

    @Test
    void registerDeletesTheDocumentWhenNeo4jFails() {
        when(graph.createStudent(any(), any(), any(), anyInt())).thenThrow(new IllegalStateException("neo4j down"));

        assertThatThrownBy(() -> service.register("Anna", "Rossi", null, "program:54", 2026))
                .isInstanceOfSatisfying(CrossStoreWriteException.class, e -> assertThat(e.compensated()).isTrue());
        verify(students).delete("student:1043");
    }

    @Test
    void registerTakesTheNextNumberOnADuplicate() {
        doThrow(new DuplicateKeyException("E11000 matriculationNumber_1", null))
                .doNothing()
                .when(students).insert(any());

        StudentRecord s = service.register("Anna", "Rossi", null, "program:54", 2026);

        assertThat(s.id()).isEqualTo("student:1044");
        assertThat(s.matriculationNumber()).isEqualTo("26-000-018");
        verify(students, times(2)).insert(any());
    }

    @Test
    void registerFindsAFreeEmail() {
        when(students.emailTaken("anna.rossi@student.example", null)).thenReturn(true);
        when(students.emailTaken("anna.rossi2@student.example", null)).thenReturn(true);

        assertThat(service.register("Anna", "Rossi", null, "program:54", 2026).email())
                .isEqualTo("anna.rossi3@student.example");
    }

    @Test
    void registerValidatesBeforeWriting() {
        when(programs.findById("program:404")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.register("Anna", "Rossi", null, "program:404", 2026))
                .isInstanceOf(ApplicationException.NotFound.class);
        assertThatThrownBy(() -> service.register("Anna", "Rossi", null, "program:54", 2030))
                .hasMessageContaining("startYear");
        when(students.emailTaken("taken@student.example", null)).thenReturn(true);
        assertThatThrownBy(() -> service.register("Anna", "Rossi", "Taken@student.example", "program:54", 2026))
                .isInstanceOfSatisfying(ApplicationException.Conflict.class, e -> assertThat(e.code()).isEqualTo("EMAIL_TAKEN"));
        verify(students, never()).insert(any());
    }

    @Test
    void slugAndMatriculationFormats() {
        assertThat(StudentAdminService.slug("José María")).isEqualTo("josemaria");
        assertThat(StudentAdminService.slug("O'Neil-Smith")).isEqualTo("oneilsmith");
        assertThat(StudentAdminService.matriculationNumber(2026, 123_456)).isEqualTo("26-123-456");
    }

    @Test
    void patchOfAMissingStudentIs404() {
        when(students.find("student:404")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.patch("student:404", Map.of("lastName", "Byron")))
                .isInstanceOf(ApplicationException.NotFound.class);
        verify(students, never()).updateProfile(any(), any(), any(), any());
    }

    @Test
    void patchRenamesInNeo4jAndUndoesOnFailure() {
        when(students.find("student:7")).thenReturn(Optional.of(ADA));
        when(students.updateProfile("student:7", "Ada", "Byron", ADA.email())).thenReturn(true);
        when(graph.renameStudent("student:7", "Ada Byron")).thenReturn(false);

        assertThatThrownBy(() -> service.patch("student:7", Map.of("lastName", "Byron")))
                .isInstanceOf(CrossStoreWriteException.class);
        verify(students).updateProfile("student:7", "Ada", "Lovelace", ADA.email()); // compensation
    }

    @Test
    void emailOnlyChangeSkipsNeo4j() {
        when(students.find("student:7")).thenReturn(Optional.of(ADA));
        when(students.updateProfile(eq("student:7"), any(), any(), any())).thenReturn(true);

        StudentRecord s = service.patch("student:7", Map.of("email", "ada@new.example"));

        assertThat(s.email()).isEqualTo("ada@new.example");
        verify(graph, never()).renameStudent(anyString(), anyString());
    }

    @Test
    void immutableAndUnknownFieldsAreRefused() {
        when(students.find("student:7")).thenReturn(Optional.of(ADA));

        assertThatThrownBy(() -> service.patch("student:7", Map.of("startYear", 2020)))
                .isInstanceOfSatisfying(ApplicationException.Invalid.class, e -> assertThat(e.code()).isEqualTo("IMMUTABLE_FIELD"));
        assertThatThrownBy(() -> service.patch("student:7", Map.of("nickname", "A")))
                .hasMessageContaining("unknown field");
        // Sending an immutable field unchanged is fine (PUT of a full record read before).
        when(students.updateProfile(any(), any(), any(), any())).thenReturn(true);
        when(graph.renameStudent(any(), any())).thenReturn(true);
        service.replace("student:7", Map.of("firstName", "Ada", "lastName", "Byron", "email", ADA.email(),
                "startYear", 2024, "id", "student:7"));
        assertThatThrownBy(() -> service.replace("student:7", Map.of("firstName", "Ada")))
                .hasMessageContaining("required");
    }

    @Test
    void deleteRestoresTheDocumentWhenNeo4jFails() {
        Map<String, Object> doc = Map.of("_id", "student:7", "firstName", "Ada");
        when(students.delete("student:7")).thenReturn(Optional.of(doc));
        doThrow(new IllegalStateException("neo4j down")).when(graph).deleteStudent("student:7");

        assertThatThrownBy(() -> service.delete("student:7")).isInstanceOf(CrossStoreWriteException.class);
        ArgumentCaptor<Map<String, Object>> restored = ArgumentCaptor.captor();
        verify(students).restore(restored.capture());
        assertThat(restored.getValue()).isEqualTo(doc);
    }

    @Test
    void deleteOfAMissingStudentIs404() {
        when(students.delete("student:404")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete("student:404")).isInstanceOf(ApplicationException.NotFound.class);
        verify(graph, never()).deleteStudent(any());
    }
}
