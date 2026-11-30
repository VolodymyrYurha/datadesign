package ch.usi.studysystem.application.program;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramCourse;
import ch.usi.studysystem.domain.program.ProgramFilter;
import ch.usi.studysystem.domain.program.ProgramGraphRepository;
import ch.usi.studysystem.domain.program.ProgramGraphRepository.ProgramProfessor;
import ch.usi.studysystem.domain.program.ProgramRepository;
import ch.usi.studysystem.domain.program.ProgramStats;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ProgramServiceTest {

    private final ProgramRepository programs = mock(ProgramRepository.class);
    private final ProgramGraphRepository graph = mock(ProgramGraphRepository.class);
    private final ProgramService service = new ProgramService(programs, graph);

    private static final Program PROGRAM = new Program("program:54", "MSc AI", "master", 120, 4, "en", null, 2, 1, 1, 10L);

    @Test
    void detailsCombinesMongoAndNeo4j() {
        ProgramCourse course = new ProgramCourse("course:1", "DDM", "elective", 1, "fall", 6.0, "en");
        ProgramProfessor prof = new ProgramProfessor("prof:1", "Marco Brambilla", 1, List.of("director"));
        when(programs.findById("program:54")).thenReturn(Optional.of(PROGRAM));
        when(programs.curriculum("program:54")).thenReturn(List.of(course));
        when(programs.stats("program:54")).thenReturn(ProgramStats.empty());
        when(graph.professors("program:54")).thenReturn(List.of(prof));

        ProgramDetails d = service.details("program:54").orElseThrow();

        assertThat(d.program()).isEqualTo(PROGRAM);
        assertThat(d.curriculum()).containsExactly(course);
        assertThat(d.professors()).containsExactly(prof);
    }

    @Test
    void missingProgramSkipsEverythingElse() {
        when(programs.findById("program:404")).thenReturn(Optional.empty());

        assertThat(service.details("program:404")).isEmpty();
        verify(programs, never()).curriculum(any());
        verify(graph, never()).professors(any());
    }

    @Test
    void cleanDropsUnknownLevelAndBlankText() {
        assertThat(ProgramService.clean(new ProgramFilter("  ", "phd"))).isEqualTo(ProgramFilter.none());
        assertThat(ProgramService.clean(new ProgramFilter("x".repeat(500), " Master ")))
                .satisfies(f -> {
                    assertThat(f.q()).hasSize(ProgramService.MAX_QUERY_LENGTH);
                    assertThat(f.level()).isEqualTo("master");
                });
    }
}
