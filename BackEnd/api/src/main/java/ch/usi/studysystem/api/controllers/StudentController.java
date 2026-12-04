package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.api.error.NotFoundException;
import ch.usi.studysystem.application.student.StudentDetails;
import ch.usi.studysystem.application.student.StudentService;
import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.student.Student;
import ch.usi.studysystem.domain.student.StudentFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/students")
@Tag(name = "Students", description = "Generated students: records and transcripts (MongoDB), classmates and next courses (Neo4j)")
public class StudentController {

    private final StudentService students;

    public StudentController(StudentService students) {
        this.students = students;
    }

    @GetMapping
    @Operation(summary = "List students (paged)",
            description = "Filters: `q` (name or matriculation number contains), `program` (id, e.g. program:54), "
                    + "`status` (active / graduated). Each item has its ECTS passed / running, average grade and "
                    + "course counts, computed from the embedded courses. Sorted by name unless `sort` says otherwise. "
                    + "Returns one page: `items`, `page`, `size`, `total` and `totalPages`. Defaults: page 1, size 20, "
                    + "max 100; `size=0` returns all rows.")
    public ApiResponse<Page<Student>> list(
            @Parameter(description = "Search text in the name or matriculation number, case-insensitive")
            @RequestParam(required = false) String q,
            @Parameter(description = "Program id, e.g. program:54, or several ids separated by commas")
            @RequestParam(required = false) String program,
            @Parameter(description = "active or graduated")
            @RequestParam(required = false) String status,
            @Parameter(description = "1-based page number")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_PAGE) int page,
            @Parameter(description = "Items per page (1-100), or 0 for all")
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE) int size,
            @Parameter(description = "Sort field: name, matriculation, level, program, start, ects, average or courses")
            @RequestParam(defaultValue = "name") String sort,
            @Parameter(description = "asc or desc")
            @RequestParam(defaultValue = "asc") String order) {
        return ApiResponse.ok(students.list(new StudentFilter(q, program, status), new PageRequest(page, size),
                SortRequest.of(sort, order)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "One student with transcript, semester results, classmates and next courses",
            description = "e.g. student:12. MongoDB: the record with ECTS and average ($lookup into programs), the "
                    + "transcript ($unwind of the embedded courses) and results per semester ($group). Neo4j: the "
                    + "students with the most shared courses (Student-TOOK->Course<-TOOK-Student) and the courses of "
                    + "the program whose prerequisites are all passed.")
    public ApiResponse<StudentDetails> get(@PathVariable String id) {
        return ApiResponse.ok(students.details(id)
                .orElseThrow(() -> new NotFoundException("No student " + id)));
    }
}
