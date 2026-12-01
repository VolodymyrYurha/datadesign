package ch.usi.studysystem.application.program;

import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramCourse;
import ch.usi.studysystem.domain.program.ProgramGraphRepository.ProgramOverlap;
import ch.usi.studysystem.domain.program.ProgramGraphRepository.ProgramPrerequisite;
import ch.usi.studysystem.domain.program.ProgramGraphRepository.ProgramProfessor;
import ch.usi.studysystem.domain.program.ProgramStats;
import java.util.List;

/**
 * Everything the program page shows, put together from both databases in one response (a view model in .NET terms):
 *
 * @param program       the record with its counts, from MongoDB
 * @param curriculum    its courses, from MongoDB
 * @param stats         how its students are doing, aggregated in MongoDB
 * @param prerequisites REQUIRES edges out of its courses, from Neo4j
 * @param professors    who teaches in it, from Neo4j
 * @param overlaps      other programs sharing courses, from Neo4j
 */
public record ProgramDetails(
        Program program,
        List<ProgramCourse> curriculum,
        ProgramStats stats,
        List<ProgramPrerequisite> prerequisites,
        List<ProgramProfessor> professors,
        List<ProgramOverlap> overlaps) {
}
