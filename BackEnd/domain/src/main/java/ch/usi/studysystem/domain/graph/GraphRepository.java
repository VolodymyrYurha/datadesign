package ch.usi.studysystem.domain.graph;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The whole graph, not one entity type: neighbourhoods, paths and degrees across every label (like an
 * {@code IGraphExplorer} in .NET). Implemented on Neo4j by {@code dal/neo4j/Neo4jGraphRepository}.
 *
 * <p>Nodes only have {@code id} and {@code name} in Neo4j; the rest of a record is in MongoDB.
 */
public interface GraphRepository {

    /**
     * Every node reachable from {@code focusId} in 1..{@code depth} hops over the given relationship types,
     * where every node on the way has one of the given labels. Closest first, at most {@code limit} nodes.
     * The focus node itself is not in the list.
     */
    List<Node> neighbourhood(String focusId, int depth, Set<GraphLabel> labels, Set<GraphRel> rels, int limit);

    /** All relationships (of the given types) whose two ends are both in {@code ids}: the edges to draw. */
    List<Edge> edgesBetween(Collection<String> ids, Set<GraphRel> rels);

    /** One shortest path between two nodes over the given types, at most {@code maxHops} long. */
    Optional<Path> shortestPath(String fromId, String toId, Set<GraphRel> rels, int maxHops);

    /** The node with how many relationships of each type and direction it has; empty if the id does not exist. */
    Optional<NodeDegree> degree(String id);

    /** Nodes with the given labels whose name contains {@code text} (case-insensitive), best matches first. */
    List<Node> search(String text, Set<GraphLabel> labels, int limit);

    /** How many nodes each label has. */
    List<Count> labelCounts();

    /** How many relationships each type has. */
    List<Count> relCounts();

    /** The most connected courses, professors and programs (students and their TOOK edges left out). */
    List<Hub> hubs(int limit);

    /** A node. {@code hops} is its distance from the focus (0 for the focus and for search results). */
    record Node(String id, String name, String label, int hops) {
    }

    /** A well-connected node: {@code degree} counts its INCLUDES, TEACHES and REQUIRES edges. */
    record Hub(String id, String name, String label, int degree) {
    }

    /** A relationship {@code from -[type]-> to} with its properties (role, type, studyYear, grade, ...). */
    record Edge(String from, String to, String type, Map<String, Object> props) {
    }

    /** A path: nodes in order and the edges between them. */
    record Path(List<Node> nodes, List<Edge> edges) {
    }

    /** A node and its degree split by relationship type and direction ({@code in} / {@code out}). */
    record NodeDegree(Node node, List<Degree> degree) {
    }

    record Degree(String type, String direction, int count) {
    }

    /** A label or relationship type with its count. */
    record Count(String name, long count) {
    }
}
