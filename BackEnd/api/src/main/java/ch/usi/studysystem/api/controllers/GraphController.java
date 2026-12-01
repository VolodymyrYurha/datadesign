package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.api.error.NotFoundException;
import ch.usi.studysystem.application.graph.GraphOverview;
import ch.usi.studysystem.application.graph.GraphService;
import ch.usi.studysystem.application.graph.GraphView;
import ch.usi.studysystem.application.graph.NodeDetails;
import ch.usi.studysystem.domain.graph.GraphRepository.Node;
import ch.usi.studysystem.domain.graph.GraphRepository.Path;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/graph")
@Tag(name = "Graph", description = "Explore the Neo4j graph: neighbourhoods, shortest paths, degrees (read-only)")
public class GraphController {

    private final GraphService graph;

    public GraphController(GraphService graph) {
        this.graph = graph;
    }

    @GetMapping("/overview")
    @Operation(summary = "Size of the graph and its most connected nodes",
            description = "Neo4j: node count per label, relationship count per type, and the courses / professors / "
                    + "programs with the most INCLUDES, TEACHES and REQUIRES edges (a COUNT subquery per node).")
    public ApiResponse<GraphOverview> overview() {
        return ApiResponse.ok(graph.overview());
    }

    @GetMapping("/search")
    @Operation(summary = "Find nodes by name",
            description = "Case-insensitive `CONTAINS` on the node name across the given labels (default all); "
                    + "names starting with the text first. At most 10 results.")
    public ApiResponse<List<Node>> search(
            @Parameter(description = "Text in the name") @RequestParam(defaultValue = "") String q,
            @Parameter(description = "Course, Professor, Program, Student (repeat or comma-separate)")
            @RequestParam(required = false) List<String> labels) {
        return ApiResponse.ok(graph.search(q, labels));
    }

    @GetMapping("/neighbourhood")
    @Operation(summary = "The nodes around a focus node and the edges between them",
            description = "e.g. focus=course:35278803. Neo4j: a variable-length path `(f)-[:TYPES*1..depth]-(n)` where "
                    + "every node on the way has one of `labels`, closest first, then the relationships between all "
                    + "returned nodes. Defaults: depth 2 (max 3), labels Course+Professor+Program, "
                    + "rels INCLUDES+TEACHES+REQUIRES, limit 150 (max 500). `truncated` says the limit cut the result.")
    public ApiResponse<GraphView> neighbourhood(
            @Parameter(description = "Id of the focus node, e.g. course:35278803") @RequestParam String focus,
            @Parameter(description = "Hops from the focus, 1-3") @RequestParam(defaultValue = "" + GraphService.DEFAULT_DEPTH) int depth,
            @Parameter(description = "Course, Professor, Program, Student") @RequestParam(required = false) List<String> labels,
            @Parameter(description = "INCLUDES, TEACHES, REQUIRES, ENROLLED_IN, TOOK") @RequestParam(required = false) List<String> rels,
            @Parameter(description = "Max nodes, 1-500") @RequestParam(defaultValue = "" + GraphService.DEFAULT_LIMIT) int limit) {
        return ApiResponse.ok(graph.neighbourhood(focus, depth, labels, rels, limit)
                .orElseThrow(() -> new NotFoundException("No node " + focus)));
    }

    @GetMapping("/path")
    @Operation(summary = "Shortest path between two nodes",
            description = "Neo4j `shortestPath((a)-[:TYPES*..10]-(b))`, in either direction. 404 when there is no path "
                    + "over the chosen relationship types.")
    public ApiResponse<Path> path(
            @Parameter(description = "Start node id") @RequestParam String from,
            @Parameter(description = "End node id") @RequestParam String to,
            @Parameter(description = "INCLUDES, TEACHES, REQUIRES, ENROLLED_IN, TOOK") @RequestParam(required = false) List<String> rels) {
        return ApiResponse.ok(graph.path(from, to, rels)
                .orElseThrow(() -> new NotFoundException("No path from " + from + " to " + to)));
    }

    @GetMapping("/nodes/{id}")
    @Operation(summary = "One node: its degree per relationship type (Neo4j) and facts from its record (MongoDB)")
    public ApiResponse<NodeDetails> node(@PathVariable String id) {
        return ApiResponse.ok(graph.node(id).orElseThrow(() -> new NotFoundException("No node " + id)));
    }
}
