package ch.usi.studysystem.application.course;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.course.Course;
import ch.usi.studysystem.domain.course.CourseFilter;
import ch.usi.studysystem.domain.course.CourseGraphRepository;
import ch.usi.studysystem.domain.course.CourseRepository;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Use cases around courses. This is where the two databases meet: the record comes from MongoDB
 * ({@link CourseRepository}) and the prerequisite graph from Neo4j ({@link CourseGraphRepository}).
 * The service only knows the two interfaces, not the stores behind them.
 */
@Service
public class CourseService {

    static final int MAX_QUERY_LENGTH = 100;
    static final Set<String> SEMESTERS = Set.of("fall", "spring");

    private final CourseRepository courses;
    private final CourseGraphRepository graph;

    public CourseService(CourseRepository courses, CourseGraphRepository graph) {
        this.courses = courses;
        this.graph = graph;
    }

    /** Cleans the filter (trims, caps the text, drops unknown semesters) and loads one page. */
    public Page<Course> list(CourseFilter filter, PageRequest page, SortRequest sort) {
        return courses.search(clean(filter), page, sort);
    }

    static CourseFilter clean(CourseFilter f) {
        String q = blankToNull(f.q());
        if (q != null && q.length() > MAX_QUERY_LENGTH) {
            q = q.substring(0, MAX_QUERY_LENGTH);
        }
        String semester = blankToNull(f.semester());
        semester = semester == null ? null : semester.toLowerCase(Locale.ROOT);
        if (semester != null && !SEMESTERS.contains(semester)) {
            semester = null;
        }
        return new CourseFilter(q, f.fullText(), semester, blankToNull(f.programId()));
    }

    /**
     * The course page: one MongoDB read for the record, then (only if it exists) the two Neo4j walks
     * and the MongoDB stats. Four queries, all visible in the query inspector under one request.
     */
    public Optional<CourseDetails> details(String id) {
        return courses.findById(id).map(course -> new CourseDetails(
                course,
                graph.prerequisites(id),
                graph.unlocks(id),
                courses.stats(id)));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
