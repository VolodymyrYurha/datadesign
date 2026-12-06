package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.application.system.DiagnosticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints that answer 200, 400 or 500 on purpose, to fill the query logs with every kind of request. */
@RestController
@RequestMapping("/api/diagnostics")
@Tag(name = "Diagnostics", description = "Demo endpoints that answer 200, 400 or 500 on purpose, to fill the logs. "
        + "Each one runs real queries first, so the log entry has spans too.")
public class DiagnosticsController {

    private final DiagnosticsService diagnostics;

    public DiagnosticsController(DiagnosticsService diagnostics) {
        this.diagnostics = diagnostics;
    }

    @GetMapping("/ok")
    @Operation(summary = "Answer 200", description = "Counts the students in MongoDB and in Neo4j.")
    public ApiResponse<Map<String, Object>> ok() {
        return ApiResponse.ok(diagnostics.ok());
    }

    @GetMapping("/bad-request")
    @Operation(summary = "Answer 400", description = "Runs one MongoDB query, then refuses the request "
            + "(error code DEMO_BAD_REQUEST).")
    public ApiResponse<Void> badRequest() {
        diagnostics.badRequest();
        return ApiResponse.ok(null);
    }

    @GetMapping("/server-error")
    @Operation(summary = "Answer 500", description = "Sends Cypher with a syntax error to Neo4j; the span keeps the "
            + "Neo4j error and the answer is 500 INTERNAL_ERROR.")
    public ApiResponse<Void> serverError() {
        diagnostics.serverError();
        return ApiResponse.ok(null);
    }
}
