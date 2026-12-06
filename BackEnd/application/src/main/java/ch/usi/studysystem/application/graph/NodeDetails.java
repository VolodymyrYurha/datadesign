package ch.usi.studysystem.application.graph;

import ch.usi.studysystem.domain.graph.GraphRepository.Degree;
import ch.usi.studysystem.domain.graph.GraphRepository.Node;
import java.util.List;

/**
 * The "Selected node" panel: the node and its degree from Neo4j, plus a few facts from its MongoDB record
 * (Neo4j nodes only have id and name).
 *
 * @param facts key/value pairs such as {@code semester=fall}, {@code ects=6}, {@code position=Full Professor};
 *              the frontend formats them (emoji semester, flag language). Empty for students.
 */
public record NodeDetails(Node node, List<Degree> degree, List<Fact> facts) {

    public record Fact(String key, Object value) {
    }
}
