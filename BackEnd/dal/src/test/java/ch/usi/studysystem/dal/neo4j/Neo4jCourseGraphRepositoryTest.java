package ch.usi.studysystem.dal.neo4j;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.course.CourseStep;
import ch.usi.studysystem.domain.db.Neo4jService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Checks that the id goes in as a parameter and that rows map to steps, with Neo4jService mocked. */
class Neo4jCourseGraphRepositoryTest {

    private final Neo4jService neo4j = mock(Neo4jService.class);
    private final Neo4jCourseGraphRepository repo = new Neo4jCourseGraphRepository(neo4j);

    @Test
    void prerequisitesPassIdAsParameterAndMapRows() {
        when(neo4j.query(eq(Neo4jCourseGraphRepository.PREREQUISITES), eq(Map.of("id", "course:1")))).thenReturn(List.of(
                Map.of("id", "course:2", "title", "Databases", "depth", 1L, "links", List.of("course:1")),
                Map.of("id", "course:3", "title", "Algorithms", "depth", 2L, "links", List.of("course:2"))));

        List<CourseStep> steps = repo.prerequisites("course:1");

        assertThat(steps).containsExactly(
                new CourseStep("course:2", "Databases", 1, List.of("course:1")),
                new CourseStep("course:3", "Algorithms", 2, List.of("course:2")));
    }

    @Test
    void unlocksWalkTheOtherWay() {
        when(neo4j.query(eq(Neo4jCourseGraphRepository.UNLOCKS), eq(Map.of("id", "x\"} DETACH DELETE n //"))))
                .thenReturn(List.of());

        assertThat(repo.unlocks("x\"} DETACH DELETE n //")).isEmpty();

        verify(neo4j).query(eq(Neo4jCourseGraphRepository.UNLOCKS), eq(Map.of("id", "x\"} DETACH DELETE n //")));
        assertThat(Neo4jCourseGraphRepository.UNLOCKS).contains("<-[:REQUIRES*1..10]-").doesNotContain("DELETE");
    }
}
