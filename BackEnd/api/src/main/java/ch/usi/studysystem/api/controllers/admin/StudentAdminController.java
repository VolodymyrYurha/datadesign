package ch.usi.studysystem.api.controllers.admin;

import ch.usi.studysystem.api.config.OpenApiConfig;
import ch.usi.studysystem.api.controllers.admin.dto.AdminRequests;
import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.application.admin.EnrolmentService;
import ch.usi.studysystem.application.admin.StudentAdminService;
import ch.usi.studysystem.domain.student.StudentRecord;
import ch.usi.studysystem.domain.student.StudentRecord.CourseEntry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin writes on students (features 1 to 6 of API-WRITE-FEATURES.md). Lives under {@code /api/admin}, so
 * {@code AdminApiKeyFilter} lets only a logged-in admin through. Every write goes to MongoDB first and Neo4j second
 * (saga with compensation); {@code meta.queries} of the response lists every step, compensations included.
 *
 * <p>Deletes answer 200 with the usual envelope instead of an empty 204, so the query inspector and Scalar still
 * show the queries that ran.
 */
@RestController
@RequestMapping("/api/admin/students")
@Tag(name = "Admin: students", description = "Register, update, delete students and manage their courses and grades. "
        + "Writes go to MongoDB first, then Neo4j; if Neo4j fails the MongoDB change is undone and the answer is "
        + "503 CROSS_STORE_ROLLED_BACK (spans named compensate:<step>). Needs a login token or X-Admin-Key.")
@SecurityRequirement(name = OpenApiConfig.OAUTH_SCHEME)
public class StudentAdminController {

    public static final String MERGE_PATCH_JSON = "application/merge-patch+json";

    private final StudentAdminService admin;
    private final EnrolmentService enrolments;

    public StudentAdminController(StudentAdminService admin, EnrolmentService enrolments) {
        this.admin = admin;
        this.enrolments = enrolments;
    }

    @GetMapping("/{id}")
    @Operation(summary = "The stored student record",
            description = "The MongoDB document as stored (no computed figures), e.g. student:12.")
    public ApiResponse<StudentRecord> get(@PathVariable String id) {
        return ApiResponse.ok(admin.get(id));
    }

    @PostMapping
    @Operation(summary = "Register a student",
            description = "Takes the next `student:<n>` id and a matriculation number `YY-0NN-NNN` from the "
                    + "`counters` collection (`findOneAndUpdate` + `$inc`, MongoDB's sequence), inserts the document, "
                    + "then `MERGE`s the Student node and its ENROLLED_IN edge in Neo4j. If Neo4j fails, the MongoDB "
                    + "document is deleted again (compensation) and the answer is 503.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Created, Location points to the student"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "VALIDATION_ERROR"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "No such program"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "EMAIL_TAKEN"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503", description = "CROSS_STORE_ROLLED_BACK")})
    public ResponseEntity<ApiResponse<StudentRecord>> register(@Valid @RequestBody AdminRequests.RegisterStudent req) {
        StudentRecord s = admin.register(req.firstName(), req.lastName(), req.email(), req.programId(), req.startYear());
        return ResponseEntity.created(URI.create("/api/students/" + s.id())).body(ApiResponse.ok(s));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a student's profile",
            description = "Replaces firstName, lastName and email (all required). `id`, `matriculationNumber` and "
                    + "`startYear` may be sent but must not change (400 IMMUTABLE_FIELD). Program and courses have their "
                    + "own endpoints. MongoDB: `updateOne` with `$set`; Neo4j: the node's name, only if it changed.")
    public ApiResponse<StudentRecord> replace(
            @PathVariable String id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    schema = @Schema(implementation = AdminRequests.ReplaceProfile.class)))
            @RequestBody Map<String, Object> body) {
        return ApiResponse.ok(admin.replace(id, body));
    }

    @PatchMapping(value = "/{id}", consumes = {MERGE_PATCH_JSON, MediaType.APPLICATION_JSON_VALUE})
    @Operation(summary = "Change some profile fields (JSON Merge Patch)",
            description = "Send only the fields to change, e.g. `{ \"lastName\": \"Rossi-Bianchi\" }` with "
                    + "`Content-Type: application/merge-patch+json` (RFC 7396). Same rules as PUT; "
                    + "`null` is refused because every profile field is required.")
    public ApiResponse<StudentRecord> patch(
            @PathVariable String id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = MERGE_PATCH_JSON,
                    schema = @Schema(implementation = AdminRequests.ReplaceProfile.class)))
            @RequestBody Map<String, Object> patch) {
        return ApiResponse.ok(admin.patch(id, patch));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a student",
            description = "MongoDB `findOneAndDelete` first (the returned document is kept), then Neo4j "
                    + "`DETACH DELETE` of the node with all its TOOK / ENROLLED_IN edges. If Neo4j fails, the document "
                    + "is inserted back (compensation). Mongo goes first because its undo is one insert.")
    public ApiResponse<Map<String, String>> delete(@PathVariable String id) {
        admin.delete(id);
        return ApiResponse.ok(Map.of("deleted", id));
    }

    @PostMapping("/{id}/courses")
    @Operation(summary = "Enrol a student in a course",
            description = "Checks in MongoDB: the student is active, the course exists and is taught in that term, "
                    + "the course was never taken before (one entry per course, no retakes). Checks in Neo4j: the program INCLUDES the course and every "
                    + "course it REQUIRES is passed (409 PREREQUISITES_MISSING with the list in `error.details`). Then "
                    + "`$push` into the embedded courses (guarded in the filter, so no double enrolment) and `MERGE` "
                    + "of the TOOK edge; if Neo4j fails the entry is `$pull`ed again.")
    public ResponseEntity<ApiResponse<CourseEntry>> enrol(@PathVariable String id,
                                                          @Valid @RequestBody AdminRequests.Enrol req) {
        CourseEntry e = enrolments.enrol(id, req.courseId(), req.semester());
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create("/api/students/" + id))
                .body(ApiResponse.ok(e));
    }

    @DeleteMapping("/{id}/courses/{courseId}")
    @Operation(summary = "Unenrol a student from a course",
            description = "Only a running enrolment (status enrolled) can be removed; graded results stay "
                    + "(409 NOT_ENROLLED). MongoDB `$pull`, then Neo4j `DELETE` of the TOOK edge; the compensation "
                    + "`$push`es the entry back.")
    public ApiResponse<Map<String, String>> unenrol(@PathVariable String id, @PathVariable String courseId) {
        enrolments.unenrol(id, courseId);
        return ApiResponse.ok(Map.of("studentId", id, "courseId", courseId, "removed", "true"));
    }

    @PutMapping("/{id}/courses/{courseId}/grade")
    @Operation(summary = "Record a grade",
            description = "Sets grade and status (passed from 4.0) of the student's entry for the course. MongoDB: "
                    + "`updateOne` with `arrayFilters` (`courses.$[e].grade`); Neo4j: `SET` on the TOOK edge. The "
                    + "compensation puts the previous grade and status back. Also corrects an earlier grade.")
    public ApiResponse<CourseEntry> grade(@PathVariable String id, @PathVariable String courseId,
                                          @Valid @RequestBody AdminRequests.Grade req) {
        return ApiResponse.ok(enrolments.recordGrade(id, courseId, req.grade()));
    }
}
