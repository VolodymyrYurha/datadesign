package ch.usi.studysystem.application.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.application.graph.NodeDetails.Fact;
import ch.usi.studysystem.domain.course.Course;
import ch.usi.studysystem.domain.course.CourseRepository;
import ch.usi.studysystem.domain.graph.GraphLabel;
import ch.usi.studysystem.domain.graph.GraphRel;
import ch.usi.studysystem.domain.graph.GraphRepository;
import ch.usi.studysystem.domain.graph.GraphRepository.Node;
import ch.usi.studysystem.domain.graph.GraphRepository.NodeDegree;
import ch.usi.studysystem.domain.professor.ProfessorRepository;
import ch.usi.studysystem.domain.program.ProgramRepository;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GraphServiceTest {

    private final GraphRepository graph = mock(GraphRepository.class);
    private final CourseRepository courses = mock(CourseRepository.class);
    private final GraphService service = new GraphService(graph, courses, mock(ProfessorRepository.class), mock(ProgramRepository.class));

    private static final Node FOCUS = new Node("course:1", "DDM", "Course", 0);

    @Test
    void neighbourhoodCapsTheLimitAndFlagsTruncation() {
        when(graph.degree("course:1")).thenReturn(Optional.of(new NodeDegree(FOCUS, List.of())));
        when(graph.neighbourhood(eq("course:1"), eq(3), any(), any(), eq(3))).thenReturn(List.of(
                new Node("prof:1", "A", "Professor", 1), new Node("prof:2", "B", "Professor", 1), new Node("prof:3", "C", "Professor", 2)));

        GraphView view = service.neighbourhood("course:1", 9, List.of(), null, 2).orElseThrow();

        assertThat(view.truncated()).isTrue();
        assertThat(view.nodes()).extracting(Node::id).containsExactly("prof:1", "prof:2");
        verify(graph).edgesBetween(eq(Set.of("course:1", "prof:1", "prof:2")), eq(GraphService.DEFAULT_RELS));
    }

    @Test
    void unknownFocusIsEmptyAndRunsNothingElse() {
        when(graph.degree("course:404")).thenReturn(Optional.empty());

        assertThat(service.neighbourhood("course:404", 2, null, null, 100)).isEmpty();
        verify(graph, never()).neighbourhood(any(), anyInt(), any(), any(), anyInt());
    }

    @Test
    void parsingKeepsKnownValuesOnly() {
        assertThat(GraphService.parseLabels(List.of("course,Student", "Hacker"))).containsExactlyInAnyOrder(GraphLabel.Course, GraphLabel.Student);
        assertThat(GraphService.parseLabels(List.of("nope"))).isEqualTo(GraphService.DEFAULT_LABELS);
        assertThat(GraphService.parseRels(List.of("took", "REQUIRES]->(x) DELETE x"))).isEqualTo(EnumSet.of(GraphRel.TOOK));
    }

    @Test
    void nodeAddsFactsFromMongo() {
        when(graph.degree("course:1")).thenReturn(Optional.of(new NodeDegree(FOCUS, List.of())));
        when(courses.findById("course:1")).thenReturn(Optional.of(new Course("course:1", "DDM", "fall", 6.0, "en",
                null, null, null, null, List.of(), List.of(), List.of())));

        NodeDetails d = service.node("course:1").orElseThrow();

        assertThat(d.facts()).containsExactly(new Fact("semester", "fall"), new Fact("ects", 6.0), new Fact("language", "en"));
    }

    @Test
    void blankSearchDoesNotQuery() {
        assertThat(service.search("   ", null)).isEmpty();
        verify(graph, never()).search(any(), any(), anyInt());
    }
}
