package ch.usi.studysystem.application.graph;

import ch.usi.studysystem.domain.graph.GraphRepository.Count;
import ch.usi.studysystem.domain.graph.GraphRepository.Hub;
import java.util.List;

/** Size of the graph per label and per relationship type, and the most connected nodes (start points). */
public record GraphOverview(List<Count> labels, List<Count> relationships, List<Hub> hubs) {
}
