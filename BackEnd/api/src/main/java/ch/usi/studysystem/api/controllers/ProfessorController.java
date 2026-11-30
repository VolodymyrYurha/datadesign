package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.api.error.NotFoundException;
import ch.usi.studysystem.application.professor.ProfessorService;
import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.professor.Professor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/professors")
@Tag(name = "Professors", description = "Professors and the courses they teach (MongoDB)")
public class ProfessorController {

    private final ProfessorService professors;

    public ProfessorController(ProfessorService professors) {
        this.professors = professors;
    }

    @GetMapping
    @Operation(summary = "List professors (paged)",
            description = "`q` filters by first or last name. Sorted by name (first, then last) unless `sort` says otherwise. "
                    + "Returns one page: `items`, `page`, `size`, `total` (all matches) and `totalPages`. "
                    + "Defaults: page 1, size 20, max size 100; `size=0` returns all rows.")
    public ApiResponse<Page<Professor>> list(
            @Parameter(description = "Part of a first or last name, case-insensitive")
            @RequestParam(required = false) String q,
            @Parameter(description = "1-based page number")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_PAGE) int page,
            @Parameter(description = "Items per page (1-100), or 0 for all")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE) int size,
            @Parameter(description = "Sort field: name, position or courses")
            @RequestParam(defaultValue = "name") String sort,
            @Parameter(description = "asc or desc")
            @RequestParam(defaultValue = "asc") String order) {
        return ApiResponse.ok(professors.list(q, new PageRequest(page, size), SortRequest.of(sort, order)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "One professor", description = "e.g. prof:95ecad00cca3b94274998db811a1beda")
    public ApiResponse<Professor> get(@PathVariable String id) {
        return ApiResponse.ok(professors.get(id)
                .orElseThrow(() -> new NotFoundException("No professor " + id)));
    }
}
