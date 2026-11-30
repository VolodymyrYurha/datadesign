package ch.usi.studysystem.api.controllers;

import ch.usi.studysystem.api.dto.ApiResponse;
import ch.usi.studysystem.application.program.ProgramService;
import ch.usi.studysystem.domain.program.Program;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/programs")
@Tag(name = "Programs", description = "Study programs of the faculty (MongoDB)")
public class ProgramController {

    private final ProgramService programs;

    public ProgramController(ProgramService programs) {
        this.programs = programs;
    }

    @GetMapping
    @Operation(summary = "List programs", description = "All programs (only a handful), bachelor first, then by name. Summary fields only.")
    public ApiResponse<List<Program>> list() {
        return ApiResponse.ok(programs.list());
    }
}
