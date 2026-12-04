package ch.usi.studysystem.application.program;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramFilter;
import ch.usi.studysystem.domain.program.ProgramGraphRepository;
import ch.usi.studysystem.domain.program.ProgramRepository;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Use cases around study programs. Like {@code CourseService}, this is where the two databases meet: records,
 * curriculum and student stats come from MongoDB ({@link ProgramRepository}), the connections to professors,
 * prerequisites and other programs from Neo4j ({@link ProgramGraphRepository}).
 */
@Service
public class ProgramService {

    static final int MAX_QUERY_LENGTH = 100;
    static final Set<String> LEVELS = Set.of("bachelor", "master");

    private final ProgramRepository programs;
    private final ProgramGraphRepository graph;

    public ProgramService(ProgramRepository programs, ProgramGraphRepository graph) {
        this.programs = programs;
        this.graph = graph;
    }

    /** Cleans the filter (trims, caps the text, drops unknown levels) and loads one page. */
    public Page<Program> list(ProgramFilter filter, PageRequest page, SortRequest sort) {
        return programs.search(clean(filter), page, sort);
    }

    static ProgramFilter clean(ProgramFilter f) {
        String q = blankToNull(f.q());
        if (q != null && q.length() > MAX_QUERY_LENGTH) {
            q = q.substring(0, MAX_QUERY_LENGTH);
        }
        String level = blankToNull(f.level());
        level = level == null ? null : level.toLowerCase(Locale.ROOT);
        if (level != null && !LEVELS.contains(level)) {
            level = null;
        }
        return new ProgramFilter(q, level);
    }

    /**
     * The program page: one MongoDB read for the record, then (only if it exists) the curriculum and stats from
     * MongoDB and three Neo4j patterns. Six queries, all visible in the query inspector under one request.
     */
    public Optional<ProgramDetails> details(String id) {
        return programs.findById(id).map(program -> new ProgramDetails(
                program,
                programs.curriculum(id),
                programs.stats(id),
                graph.prerequisites(id),
                graph.professors(id),
                graph.overlaps(id)));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
