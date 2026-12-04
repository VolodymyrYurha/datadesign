package ch.usi.studysystem.application.graph;

import ch.usi.studysystem.domain.graph.GraphRepository.Edge;
import ch.usi.studysystem.domain.graph.GraphRepository.Node;
import java.util.List;

/**
 * What the graph canvas draws: the focus, the nodes around it and the edges between all of them.
 *
 * @param truncated true when the limit cut the neighbourhood (there are more nodes than shown)
 */
public record GraphView(Node focus, List<Node> nodes, List<Edge> edges, boolean truncated) {
}
