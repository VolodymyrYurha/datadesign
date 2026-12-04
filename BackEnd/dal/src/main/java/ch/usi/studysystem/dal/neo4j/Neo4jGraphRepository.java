package ch.usi.studysystem.dal.neo4j;

import ch.usi.studysystem.domain.db.Neo4jService;
import ch.usi.studysystem.domain.graph.GraphLabel;
import ch.usi.studysystem.domain.graph.GraphRel;
import ch.usi.studysystem.domain.graph.GraphRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

/**
 * {@link GraphRepository} on Neo4j: the queries behind the Graph page.
 *
 * <p>Same rules as {@link Neo4jCourseGraphRepository}: every value from outside is a {@code $parameter}, and every
 * query goes through {@link Neo4jService} (timed, logged, shown in the query inspector). Two things Cypher cannot
 * take as a parameter are written into the text instead: the relationship types of a pattern
 * ({@code -[:TEACHES|REQUIRES*1..2]-}) and the bounds of a variable-length path. Both only come from the
 * {@link GraphRel} / {@link GraphLabel} enums and a clamped {@code int}, so a request cannot change the query.
 * Like building a SQL {@code IN} list from an enum instead of from user text.
 */
@Repository
public class Neo4jGraphRepository implements GraphRepository {

    /**
     * Variable-length path from the focus, filtered by relationship type (in the pattern) and by label (every node
     * on the way). {@code min(length(path))} keeps the shortest distance when a node is reached several ways.
     * {@code %s} = focus label, {@code %s} = types, {@code %d} = depth.
     */
    static final String NEIGHBOURHOOD = """
            MATCH (f:%s {id: $focus})
            MATCH path = (f)-[:%s*1..%d]-(n)
            WHERE n <> f AND all(x IN nodes(path)[1..] WHERE any(l IN labels(x) WHERE l IN $labels))
            WITH n, min(length(path)) AS hops
            RETURN n.id AS id, n.name AS name, labels(n)[0] AS label, hops
            ORDER BY hops, name
            LIMIT $limit""";

    /** The induced subgraph: relationships with both ends in the given id set. {@code %s} = types. */
    static final String EDGES = """
            MATCH (a)-[r:%s]->(b)
            WHERE a.id IN $ids AND b.id IN $ids
            RETURN a.id AS from, b.id AS to, type(r) AS type, properties(r) AS props
            LIMIT $limit""";

    /**
     * {@code shortestPath} between two nodes, in either direction. Returns lists of maps (Cypher list
     * comprehensions), so one row carries the whole path. {@code %s} = from label, to label, types; {@code %d} = max hops.
     */
    static final String SHORTEST_PATH = """
            MATCH (a:%s {id: $from}), (b:%s {id: $to})
            MATCH path = shortestPath((a)-[:%s*..%d]-(b))
            RETURN [n IN nodes(path) | {id: n.id, name: n.name, label: labels(n)[0]}] AS nodes,
                   [r IN relationships(path) | {from: startNode(r).id, to: endNode(r).id, type: type(r), props: properties(r)}] AS edges""";

    /** Degree of one node, grouped by relationship type and direction (aggregation). {@code %s} = label. */
    static final String DEGREE = """
            MATCH (n:%s {id: $id})
            OPTIONAL MATCH (n)-[r]-()
            WITH n, type(r) AS type, CASE WHEN startNode(r) = n THEN 'out' ELSE 'in' END AS direction, count(r) AS count
            RETURN n.id AS id, n.name AS name, labels(n)[0] AS label,
                   collect(CASE WHEN type IS NULL THEN null ELSE {type: type, direction: direction, count: count} END) AS degree""";

    /** Name search across labels; names that start with the text come first, then shorter names. */
    static final String SEARCH = """
            MATCH (n)
            WHERE any(l IN labels(n) WHERE l IN $labels) AND toLower(n.name) CONTAINS toLower($text)
            RETURN n.id AS id, n.name AS name, labels(n)[0] AS label, 0 AS hops
            ORDER BY CASE WHEN toLower(n.name) STARTS WITH toLower($text) THEN 0 ELSE 1 END, size(n.name), name
            LIMIT $limit""";

    static final String LABEL_COUNTS = """
            MATCH (n)
            RETURN labels(n)[0] AS name, count(*) AS count
            ORDER BY name""";

    static final String REL_COUNTS = """
            MATCH ()-[r]->()
            RETURN type(r) AS name, count(*) AS count
            ORDER BY name""";

    /** Most connected nodes, counting only the curriculum edges (a COUNT subquery per node). */
    static final String HUBS = """
            MATCH (n)
            WHERE n:Course OR n:Professor OR n:Program
            RETURN n.id AS id, n.name AS name, labels(n)[0] AS label,
                   COUNT { (n)-[:TEACHES|REQUIRES|INCLUDES]-() } AS degree
            ORDER BY degree DESC, name
            LIMIT $limit""";

    /** Safety cap on the edges of one view. */
    static final int MAX_EDGES = 3000;

    private final Neo4jService neo4j;

    public Neo4jGraphRepository(Neo4jService neo4j) {
        this.neo4j = neo4j;
    }

    @Override
    public List<Node> neighbourhood(String focusId, int depth, Set<GraphLabel> labels, Set<GraphRel> rels, int limit) {
        Optional<GraphLabel> focus = GraphLabel.ofId(focusId);
        if (focus.isEmpty() || rels.isEmpty() || labels.isEmpty()) {
            return List.of();
        }
        String cypher = NEIGHBOURHOOD.formatted(focus.get().name(), types(rels), Math.max(1, Math.min(depth, 3)));
        return neo4j.query(cypher, Map.of("focus", focusId, "labels", names(labels), "limit", limit)).stream()
                .map(Neo4jGraphRepository::toNode)
                .toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Edge> edgesBetween(Collection<String> ids, Set<GraphRel> rels) {
        if (ids.isEmpty() || rels.isEmpty()) {
            return List.of();
        }
        return neo4j.query(EDGES.formatted(types(rels)), Map.of("ids", List.copyOf(ids), "limit", MAX_EDGES)).stream()
                .map(Neo4jGraphRepository::toEdge)
                .toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<Path> shortestPath(String fromId, String toId, Set<GraphRel> rels, int maxHops) {
        Optional<GraphLabel> from = GraphLabel.ofId(fromId);
        Optional<GraphLabel> to = GraphLabel.ofId(toId);
        if (from.isEmpty() || to.isEmpty() || rels.isEmpty() || fromId.equals(toId)) {
            return Optional.empty();
        }
        String cypher = SHORTEST_PATH.formatted(from.get().name(), to.get().name(), types(rels), Math.max(1, Math.min(maxHops, 15)));
        return neo4j.query(cypher, Map.of("from", fromId, "to", toId)).stream().findFirst().map(row -> new Path(
                ((List<Map<String, Object>>) row.get("nodes")).stream().map(Neo4jGraphRepository::toNode).toList(),
                ((List<Map<String, Object>>) row.get("edges")).stream().map(Neo4jGraphRepository::toEdge).toList()));
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<NodeDegree> degree(String id) {
        Optional<GraphLabel> label = GraphLabel.ofId(id);
        if (label.isEmpty()) {
            return Optional.empty();
        }
        return neo4j.query(DEGREE.formatted(label.get().name()), Map.of("id", id)).stream().findFirst().map(row -> new NodeDegree(
                toNode(row),
                ((List<Map<String, Object>>) row.getOrDefault("degree", List.of())).stream()
                        .map(d -> new Degree((String) d.get("type"), (String) d.get("direction"), toInt(d.get("count"))))
                        .sorted((a, b) -> b.count() - a.count())
                        .toList()));
    }

    @Override
    public List<Node> search(String text, Set<GraphLabel> labels, int limit) {
        if (labels.isEmpty()) {
            return List.of();
        }
        return neo4j.query(SEARCH, Map.of("text", text, "labels", names(labels), "limit", limit)).stream()
                .map(Neo4jGraphRepository::toNode)
                .toList();
    }

    @Override
    public List<Count> labelCounts() {
        return counts(LABEL_COUNTS);
    }

    @Override
    public List<Count> relCounts() {
        return counts(REL_COUNTS);
    }

    @Override
    public List<Hub> hubs(int limit) {
        return neo4j.query(HUBS, Map.of("limit", limit)).stream()
                .map(r -> new Hub((String) r.get("id"), (String) r.get("name"), (String) r.get("label"), toInt(r.get("degree"))))
                .toList();
    }

    private List<Count> counts(String cypher) {
        return neo4j.query(cypher).stream()
                .map(r -> new Count((String) r.get("name"), ((Number) r.get("count")).longValue()))
                .toList();
    }

    /** TEACHES|REQUIRES, in enum order so the same choice always gives the same query text. */
    static String types(Set<GraphRel> rels) {
        return rels.stream().sorted().map(Enum::name).collect(Collectors.joining("|"));
    }

    private static List<String> names(Set<GraphLabel> labels) {
        return labels.stream().sorted().map(Enum::name).toList();
    }

    static Node toNode(Map<String, Object> row) {
        return new Node((String) row.get("id"), (String) row.get("name"), (String) row.get("label"), toInt(row.get("hops")));
    }

    @SuppressWarnings("unchecked")
    static Edge toEdge(Map<String, Object> row) {
        Map<String, Object> props = new LinkedHashMap<>((Map<String, Object>) row.getOrDefault("props", Map.of()));
        return new Edge((String) row.get("from"), (String) row.get("to"), (String) row.get("type"), props);
    }

    private static int toInt(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }
}
