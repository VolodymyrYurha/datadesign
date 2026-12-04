package ch.usi.studysystem.api.controllers.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request bodies of the admin write endpoints. The annotations are Jakarta Bean Validation, checked by
 * {@code @Valid} before the controller runs (like DataAnnotations + {@code [ApiController]} in ASP.NET);
 * rules that need the database are checked in the services.
 */
public final class AdminRequests {

    private AdminRequests() {
    }

    public static final String SEMESTER = "^\\d{4}-(fall|spring)$";

    @Schema(description = "A new student. id, matriculation number and (if left out) email are generated.")
    public record RegisterStudent(
            @Schema(example = "Anna") @NotBlank @Size(max = 100) String firstName,
            @Schema(example = "Rossi") @NotBlank @Size(max = 100) String lastName,
            @Schema(description = "Optional. Default: first.last@student.example, with 2, 3, ... on a clash",
                    example = "null", nullable = true) @Email String email,
            @Schema(example = "program:54") @NotBlank String programId,
            @Schema(description = "Optional. Default: the current academic year", example = "2026", nullable = true)
            Integer startYear) {
    }

    @Schema(description = "Enrol in a course for one semester. The term must match the course (fall / spring).")
    public record Enrol(
            @Schema(example = "course:35278206") @NotBlank String courseId,
            @Schema(example = "2026-fall") @NotBlank @Pattern(regexp = SEMESTER, message = "like 2026-fall or 2027-spring")
            String semester) {
    }

    @Schema(description = "A grade for the student's entry of the course. Status follows: passed from 4.0, failed below.")
    public record Grade(
            @Schema(example = "4.75", description = "Swiss scale 1.0 to 6.0, steps of 0.25")
            @NotNull @DecimalMin("1.0") @DecimalMax("6.0") Double grade) {
    }

    @Schema(description = "The whole profile (PUT). id, matriculationNumber and startYear may be sent but must not change.")
    public record ReplaceProfile(
            @Schema(example = "Anna") String firstName,
            @Schema(example = "Rossi-Bianchi") String lastName,
            @Schema(example = "anna.rossi@student.example") String email) {
    }
}
