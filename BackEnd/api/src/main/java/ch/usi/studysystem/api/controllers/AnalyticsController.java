package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.api.error.NotFoundException;
import ch.usi.studysystem.application.analytics.AnalyticsService;
import ch.usi.studysystem.domain.analytics.AnalyticsRun;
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
@RequestMapping("/api/analytics")
@Tag(name = "Analytics", description = "Spark job results over the query logs (computed by Spark, stored in Elasticsearch)")
public class AnalyticsController {

    private final AnalyticsService analytics;

    public AnalyticsController(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    @GetMapping
    @Operation(summary = "Latest Spark run",
            description = "Results of the newest run of DataPipeline/spark/query_log_analytics.py: overview, per-DB latency, "
                    + "endpoints, slowest query shapes, repeated queries (N+1), timeline, RDD vs DataFrame and JSON vs Parquet. "
                    + "Each section carries the Spark SQL that produced it. 404 until the job has run once.")
    public ApiResponse<AnalyticsRun> latest() {
        return ApiResponse.ok(analytics.latest()
                .orElseThrow(() -> new NotFoundException("The Spark job has not run yet (docker compose up spark)")));
    }

    @GetMapping("/runs")
    @Operation(summary = "Recent Spark runs", description = "Newest first, without their sections.")
    public ApiResponse<List<AnalyticsRun>> runs(
            @Parameter(description = "How many runs (1-50)") @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.ok(analytics.runs(limit));
    }

    @GetMapping("/runs/{runId}")
    @Operation(summary = "One Spark run with its sections")
    public ApiResponse<AnalyticsRun> run(@PathVariable String runId) {
        return ApiResponse.ok(analytics.get(runId)
                .orElseThrow(() -> new NotFoundException("No Spark run with id " + runId)));
    }
}
