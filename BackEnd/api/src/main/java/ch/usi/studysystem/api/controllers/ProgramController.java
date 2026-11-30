package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.api.error.NotFoundException;
import ch.usi.studysystem.application.program.ProgramDetails;
import ch.usi.studysystem.application.program.ProgramService;
import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/programs")
@Tag(name = "Programs", description = "Study programs (MongoDB) and how they connect to courses, professors and each other (Neo4j)")
public class ProgramController {

    private final ProgramService programs;

    public ProgramController(ProgramService programs) {
        this.programs = programs;
    }

    @GetMapping
    @Operation(summary = "List programs (paged)",
            description = "Filters: `q` (name contains), `level` (bachelor / master). Each item has its course counts "
                    + "(compulsory / elective) and its number of students. Sorted by name unless `sort` says otherwise. "
                    + "Returns one page: `items`, `page`, `size`, `total` and `totalPages`. Defaults: page 1, size 20, "
                    + "max 100; `size=0` returns all rows. List items leave out the description.")
    public ApiResponse<Page<Program>> list(
            @Parameter(description = "Search text in the name, case-insensitive")
            @RequestParam(required = false) String q,
            @Parameter(description = "bachelor or master")
            @RequestParam(required = false) String level,
            @Parameter(description = "1-based page number")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_PAGE) int page,
            @Parameter(description = "Items per page (1-100), or 0 for all")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE) int size,
            @Parameter(description = "Sort field: name, level, ects, duration, courses or students")
            @RequestParam(defaultValue = "name") String sort,
            @Parameter(description = "asc or desc")
            @RequestParam(defaultValue = "asc") String order) {
        return ApiResponse.ok(programs.list(new ProgramFilter(q, level), new PageRequest(page, size), SortRequest.of(sort, order)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "One program with its curriculum, students and graph connections",
            description = "e.g. program:54. MongoDB: the record with counts, the curriculum (from the courses side) and "
                    + "the students' results ($facet). Neo4j: prerequisite edges inside the program, its teaching staff "
                    + "(Program-INCLUDES->Course<-TEACHES-Professor) and programs sharing courses with it.")
    public ApiResponse<ProgramDetails> get(@PathVariable String id) {
        return ApiResponse.ok(programs.details(id)
                .orElseThrow(() -> new NotFoundException("No program " + id)));
    }
}
