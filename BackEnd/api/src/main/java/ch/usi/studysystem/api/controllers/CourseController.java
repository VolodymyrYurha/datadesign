package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.api.error.NotFoundException;
import ch.usi.studysystem.application.course.CourseDetails;
import ch.usi.studysystem.application.course.CourseService;
import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.course.Course;
import ch.usi.studysystem.domain.course.CourseFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/courses")
@Tag(name = "Courses", description = "Courses (MongoDB) and their prerequisite graph (Neo4j)")
public class CourseController {

    private final CourseService courses;

    public CourseController(CourseService courses) {
        this.courses = courses;
    }

    @GetMapping
    @Operation(summary = "List courses (paged)",
            description = "Filters: `q` (title contains, or a full-text search over title, description and objectives with "
                    + "`fullText=true`), `semester` (fall / spring), `programId`. Sorted by title unless `sort` says otherwise. "
                    + "Returns one page: `items`, `page`, `size`, `total` and `totalPages`. Defaults: page 1, size 20, "
                    + "max 100; `size=0` returns all rows. List items leave out the long texts.")
    public ApiResponse<Page<Course>> list(
            @Parameter(description = "Search text, case-insensitive")
            @RequestParam(required = false) String q,
            @Parameter(description = "false: title only (regex). true: MongoDB $text over title, description and objectives")
            @RequestParam(defaultValue = "false") boolean fullText,
            @Parameter(description = "fall or spring")
            @RequestParam(required = false) String semester,
            @Parameter(description = "Only courses of this program, e.g. program:54, or of any of several ids separated by commas")
            @RequestParam(required = false) String programId,
            @Parameter(description = "1-based page number")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_PAGE) int page,
            @Parameter(description = "Items per page (1-100), or 0 for all")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE) int size,
            @Parameter(description = "Sort field: title, semester, ects, language or professors")
            @RequestParam(defaultValue = "title") String sort,
            @Parameter(description = "asc or desc")
            @RequestParam(defaultValue = "asc") String order) {
        CourseFilter filter = new CourseFilter(q, fullText, semester, programId);
        return ApiResponse.ok(courses.list(filter, new PageRequest(page, size), SortRequest.of(sort, order)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "One course with its prerequisite graph and stats",
            description = "e.g. course:35265626. Combines MongoDB (record, $lookup of program levels, student stats) "
                    + "and Neo4j (prerequisites and unlocks over REQUIRES*1..10).")
    public ApiResponse<CourseDetails> get(@PathVariable String id) {
        return ApiResponse.ok(courses.details(id)
                .orElseThrow(() -> new NotFoundException("No course " + id)));
    }
}
