package ch.usi.studysystem.application.graph;

import ch.usi.studysystem.application.graph.NodeDetails.Fact;
import ch.usi.studysystem.domain.course.CourseRepository;
import ch.usi.studysystem.domain.graph.GraphLabel;
import ch.usi.studysystem.domain.graph.GraphRel;
import ch.usi.studysystem.domain.graph.GraphRepository;
import ch.usi.studysystem.domain.graph.GraphRepository.Edge;
import ch.usi.studysystem.domain.graph.GraphRepository.Node;
import ch.usi.studysystem.domain.graph.GraphRepository.Path;
import ch.usi.studysystem.domain.professor.ProfessorRepository;
import ch.usi.studysystem.domain.program.ProgramRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * Use cases of the Graph page. Turns the raw request values (strings) into allow-listed enums and clamped numbers,
 * then asks {@link GraphRepository} (Neo4j). The selected-node panel is polyglot: the degree from Neo4j and a
 * few facts from the MongoDB record of the same id.
 */
@Service
public class GraphService {

    public static final int DEFAULT_DEPTH = 2;
    public static final int MAX_DEPTH = 3;
    public static final int DEFAULT_LIMIT = 150;
    public static final int MAX_LIMIT = 500;
    static final int MAX_PATH_HOPS = 10;
    static final int SEARCH_LIMIT = 10;
    static final int HUB_LIMIT = 20;
    static final int MAX_QUERY_LENGTH = 100;

    /** Students and their thousands of TOOK edges are off by default, like in the Figma screen. */
    static final Set<GraphLabel> DEFAULT_LABELS = EnumSet.of(GraphLabel.Course, GraphLabel.Professor, GraphLabel.Program);
    static final Set<GraphRel> DEFAULT_RELS = EnumSet.of(GraphRel.INCLUDES, GraphRel.TEACHES, GraphRel.REQUIRES);

    private final GraphRepository graph;
    private final CourseRepository courses;
    private final ProfessorRepository professors;
    private final ProgramRepository programs;

    public GraphService(GraphRepository graph, CourseRepository courses, ProfessorRepository professors, ProgramRepository programs) {
        this.graph = graph;
        this.courses = courses;
        this.professors = professors;
        this.programs = programs;
    }

    /**
     * The neighbourhood of a node: two Neo4j queries, the nodes (variable-length path) and then the edges between
     * them. Empty if the focus does not exist.
     */
    public Optional<GraphView> neighbourhood(String focusId, int depth, Collection<String> labels, Collection<String> rels, int limit) {
        return graph.degree(focusId).map(d -> {
            Set<GraphLabel> ls = parseLabels(labels);
            Set<GraphRel> rs = parseRels(rels);
            int cap = clamp(limit, 1, MAX_LIMIT);
            List<Node> nodes = graph.neighbourhood(focusId, clamp(depth, 1, MAX_DEPTH), ls, rs, cap + 1);
            boolean truncated = nodes.size() > cap;
            if (truncated) {
                nodes = nodes.subList(0, cap);
            }
            Set<String> ids = new LinkedHashSet<>();
            ids.add(focusId);
            nodes.forEach(n -> ids.add(n.id()));
            List<Edge> edges = graph.edgesBetween(ids, rs);
            return new GraphView(d.node(), nodes, edges, truncated);
        });
    }

    /** Shortest path between two nodes over the chosen relationship types. */
    public Optional<Path> path(String fromId, String toId, Collection<String> rels) {
        return graph.shortestPath(fromId, toId, parseRels(rels), MAX_PATH_HOPS);
    }

    /** The selected node: degree from Neo4j, facts from MongoDB (only if the node exists). */
    public Optional<NodeDetails> node(String id) {
        return graph.degree(id).map(d -> new NodeDetails(d.node(), d.degree(), facts(id)));
    }

    public List<Node> search(String text, Collection<String> labels) {
        String q = text == null ? "" : text.strip();
        if (q.isEmpty()) {
            return List.of();
        }
        if (q.length() > MAX_QUERY_LENGTH) {
            q = q.substring(0, MAX_QUERY_LENGTH);
        }
        Set<GraphLabel> ls = labels == null || labels.isEmpty() ? EnumSet.allOf(GraphLabel.class) : parseLabels(labels);
        return graph.search(q, ls, SEARCH_LIMIT);
    }

    public GraphOverview overview() {
        return new GraphOverview(graph.labelCounts(), graph.relCounts(), graph.hubs(HUB_LIMIT));
    }

    private List<Fact> facts(String id) {
        List<Fact> facts = new ArrayList<>();
        switch (GraphLabel.ofId(id).orElse(GraphLabel.Student)) {
            case Course -> courses.findById(id).ifPresent(c -> {
                add(facts, "semester", c.semester());
                add(facts, "ects", c.ects());
                add(facts, "language", c.language());
            });
            case Professor -> professors.findById(id).ifPresent(p -> {
                add(facts, "position", p.position());
                add(facts, "courses", p.courses() == null ? null : p.courses().size());
            });
            case Program -> programs.findById(id).ifPresent(p -> {
                add(facts, "level", p.level());
                add(facts, "ects", p.ects());
                add(facts, "semesters", p.durationSemesters());
                add(facts, "language", p.language());
            });
            case Student -> {
                // No student repository yet: the panel shows the Neo4j part only.
            }
        }
        return facts;
    }

    private static void add(List<Fact> facts, String key, Object value) {
        if (value != null) {
            facts.add(new Fact(key, value));
        }
    }

    /** Known labels only; nothing valid -> the defaults. Comma-separated values are split too ("Course,Program"). */
    static Set<GraphLabel> parseLabels(Collection<String> raw) {
        Set<GraphLabel> out = EnumSet.noneOf(GraphLabel.class);
        split(raw).forEach(s -> GraphLabel.parse(s).ifPresent(out::add));
        return out.isEmpty() ? EnumSet.copyOf(DEFAULT_LABELS) : out;
    }

    static Set<GraphRel> parseRels(Collection<String> raw) {
        Set<GraphRel> out = EnumSet.noneOf(GraphRel.class);
        split(raw).forEach(s -> GraphRel.parse(s).ifPresent(out::add));
        return out.isEmpty() ? EnumSet.copyOf(DEFAULT_RELS) : out;
    }

    private static Stream<String> split(Collection<String> raw) {
        return raw == null ? Stream.empty() : raw.stream().filter(s -> s != null).flatMap(s -> Stream.of(s.split(",")));
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }
}
