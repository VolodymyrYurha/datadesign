package ch.usi.studysystem.application.program;

import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramRepository;
import java.util.List;
import org.springframework.stereotype.Service;

/** Use cases around study programs. For now only the list (used by the course filter). */
@Service
public class ProgramService {

    private final ProgramRepository programs;

    public ProgramService(ProgramRepository programs) {
        this.programs = programs;
    }

    public List<Program> list() {
        return programs.findAll();
    }
}
