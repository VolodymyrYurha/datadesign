package ch.usi.studysystem.dal.neo4j;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.db.Neo4jService;
import ch.usi.studysystem.domain.graph.GraphLabel;
import ch.usi.studysystem.domain.graph.GraphRel;
import ch.usi.studysystem.domain.graph.GraphRepository.Degree;
import ch.usi.studysystem.domain.graph.GraphRepository.Edge;
import ch.usi.studysystem.domain.graph.GraphRepository.Node;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Checks the generated Cypher (types and depth from enums only), the parameters and the row mapping. */
class Neo4jGraphRepositoryTest {

    private final Neo4jService neo4j = mock(Neo4jService.class);
    private final Neo4jGraphRepository repo = new Neo4jGraphRepository(neo4j);

    @Test
    @SuppressWarnings("unchecked")
    void neighbourhoodBuildsPatternFromEnumsAndPassesValuesAsParameters() {
        when(neo4j.query(anyString(), anyMap())).thenReturn(List.of(
                Map.of("id", "prof:1", "name", "Marco Brambilla", "label", "Professor", "hops", 1L)));

        List<Node> nodes = repo.neighbourhood("course:1", 2, EnumSet.of(GraphLabel.Professor, GraphLabel.Course),
                EnumSet.of(GraphRel.REQUIRES, GraphRel.TEACHES), 50);

        ArgumentCaptor<String> cypher = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Map<String, Object>> params = ArgumentCaptor.forClass(Map.class);
        verify(neo4j).query(cypher.capture(), params.capture());
        assertThat(cypher.getValue()).contains("MATCH (f:Course {id: $focus})", "-[:TEACHES|REQUIRES*1..2]-");
        assertThat(params.getValue()).containsEntry("focus", "course:1")
                .containsEntry("labels", List.of("Course", "Professor"))
                .containsEntry("limit", 50);
        assertThat(nodes).containsExactly(new Node("prof:1", "Marco Brambilla", "Professor", 1));
    }

    @Test
    void depthIsClampedAndUnknownIdsNeverReachNeo4j() {
        when(neo4j.query(anyString(), anyMap())).thenReturn(List.of());

        repo.neighbourhood("course:1", 99, EnumSet.of(GraphLabel.Course), EnumSet.of(GraphRel.REQUIRES), 10);
        verify(neo4j).query(org.mockito.ArgumentMatchers.contains("*1..3]"), anyMap());

        assertThat(repo.neighbourhood("x\"}) DETACH DELETE n //", 2, EnumSet.of(GraphLabel.Course),
                EnumSet.of(GraphRel.REQUIRES), 10)).isEmpty();
        assertThat(repo.degree("nope:1")).isEmpty();
        verify(neo4j, never()).query(org.mockito.ArgumentMatchers.contains("DELETE"), any());
    }

    @Test
    void edgesKeepTheirProperties() {
        when(neo4j.query(anyString(), anyMap())).thenReturn(List.of(
                Map.of("from", "program:54", "to", "course:1", "type", "INCLUDES",
                        "props", Map.of("type", "compulsory", "studyYear", 1L))));

        List<Edge> edges = repo.edgesBetween(List.of("program:54", "course:1"), EnumSet.of(GraphRel.INCLUDES));

        assertThat(edges).containsExactly(new Edge("program:54", "course:1", "INCLUDES", Map.of("type", "compulsory", "studyYear", 1L)));
        verify(neo4j).query(eq(Neo4jGraphRepository.EDGES.formatted("INCLUDES")),
                eq(Map.of("ids", List.of("program:54", "course:1"), "limit", Neo4jGraphRepository.MAX_EDGES)));
    }

    @Test
    void shortestPathMapsNodesAndEdges() {
        when(neo4j.query(anyString(), anyMap())).thenReturn(List.of(Map.of(
                "nodes", List.of(
                        Map.of("id", "prof:1", "name", "Marco Brambilla", "label", "Professor"),
                        Map.of("id", "course:1", "name", "Data Design & Modeling", "label", "Course")),
                "edges", List.of(Map.of("from", "prof:1", "to", "course:1", "type", "TEACHES", "props", Map.of("role", "director"))))));

        var path = repo.shortestPath("prof:1", "course:1", EnumSet.of(GraphRel.TEACHES), 10).orElseThrow();

        assertThat(path.nodes()).extracting(Node::id).containsExactly("prof:1", "course:1");
        assertThat(path.edges()).singleElement().satisfies(e -> assertThat(e.props()).containsEntry("role", "director"));
        verify(neo4j).query(org.mockito.ArgumentMatchers.contains("shortestPath((a)-[:TEACHES*..10]-(b))"),
                eq(Map.of("from", "prof:1", "to", "course:1")));
    }

    @Test
    void degreeIsSortedMostFirst() {
        when(neo4j.query(anyString(), anyMap())).thenReturn(List.of(Map.of(
                "id", "course:1", "name", "DDM", "label", "Course",
                "degree", List.of(Map.of("type", "TEACHES", "direction", "in", "count", 1L),
                        Map.of("type", "TOOK", "direction", "in", "count", 83L)))));

        var d = repo.degree("course:1").orElseThrow();

        assertThat(d.node().name()).isEqualTo("DDM");
        assertThat(d.degree()).containsExactly(new Degree("TOOK", "in", 83), new Degree("TEACHES", "in", 1));
    }
}
