package ch.usi.studysystem.dal.neo4j;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.db.Neo4jService;
import ch.usi.studysystem.domain.program.ProgramGraphRepository.ProgramOverlap;
import ch.usi.studysystem.domain.program.ProgramGraphRepository.ProgramPrerequisite;
import ch.usi.studysystem.domain.program.ProgramGraphRepository.ProgramProfessor;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Checks that the id goes in as a parameter and that rows map to records, with Neo4jService mocked. */
class Neo4jProgramGraphRepositoryTest {

    private final Neo4jService neo4j = mock(Neo4jService.class);
    private final Neo4jProgramGraphRepository repo = new Neo4jProgramGraphRepository(neo4j);
    private static final Map<String, Object> ID = Map.of("id", "program:54");

    @Test
    void prerequisitesFlagEdgesLeavingTheProgram() {
        when(neo4j.query(eq(Neo4jProgramGraphRepository.PREREQUISITES), eq(ID))).thenReturn(List.of(
                Map.of("courseId", "course:2", "title", "Deep Learning", "requiresId", "course:1",
                        "requiresTitle", "Machine Learning", "inProgram", true),
                Map.of("courseId", "course:3", "title", "Robotics", "requiresId", "course:9",
                        "requiresTitle", "Linear Algebra", "inProgram", false)));

        assertThat(repo.prerequisites("program:54")).containsExactly(
                new ProgramPrerequisite("course:2", "Deep Learning", "course:1", "Machine Learning", true),
                new ProgramPrerequisite("course:3", "Robotics", "course:9", "Linear Algebra", false));
    }

    @Test
    void professorsAreGroupedWithRoles() {
        when(neo4j.query(eq(Neo4jProgramGraphRepository.PROFESSORS), eq(ID))).thenReturn(List.of(
                Map.of("professorId", "prof:1", "name", "Marco Brambilla", "courses", 3L, "roles", List.of("director", "assistant"))));

        assertThat(repo.professors("program:54"))
                .containsExactly(new ProgramProfessor("prof:1", "Marco Brambilla", 3, List.of("assistant", "director")));
        assertThat(Neo4jProgramGraphRepository.PROFESSORS).contains("<-[t:TEACHES]-", "$id");
    }

    @Test
    void overlapsExcludeTheProgramItself() {
        when(neo4j.query(eq(Neo4jProgramGraphRepository.OVERLAPS), eq(ID))).thenReturn(List.of(
                Map.of("programId", "program:22", "name", "MSc Informatics", "sharedCourses", 12L)));

        assertThat(repo.overlaps("program:54")).containsExactly(new ProgramOverlap("program:22", "MSc Informatics", 12));
        assertThat(Neo4jProgramGraphRepository.OVERLAPS).contains("WHERE o <> p");
    }
}
