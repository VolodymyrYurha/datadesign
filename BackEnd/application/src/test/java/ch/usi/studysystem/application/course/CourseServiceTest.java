package ch.usi.studysystem.application.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.course.Course;
import ch.usi.studysystem.domain.course.CourseFilter;
import ch.usi.studysystem.domain.course.CourseGraphRepository;
import ch.usi.studysystem.domain.course.CourseRepository;
import ch.usi.studysystem.domain.course.CourseStats;
import ch.usi.studysystem.domain.course.CourseStep;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CourseServiceTest {

    private final CourseRepository courses = mock(CourseRepository.class);
    private final CourseGraphRepository graph = mock(CourseGraphRepository.class);
    private final CourseService service = new CourseService(courses, graph);

    private static final Course COURSE = new Course("course:1", "DDM", "fall", 6.0, "en", null, null, null, null,
            List.of(), List.of(), List.of());

    @Test
    void detailsCombinesMongoAndNeo4j() {
        CourseStep step = new CourseStep("course:2", "Databases", 1, List.of("course:1"));
        when(courses.findById("course:1")).thenReturn(Optional.of(COURSE));
        when(graph.prerequisites("course:1")).thenReturn(List.of(step));
        when(graph.unlocks("course:1")).thenReturn(List.of());
        when(courses.stats("course:1")).thenReturn(CourseStats.empty());

        CourseDetails d = service.details("course:1").orElseThrow();

        assertThat(d.course()).isEqualTo(COURSE);
        assertThat(d.prerequisites()).containsExactly(step);
    }

    @Test
    void missingCourseSkipsTheGraph() {
        when(courses.findById("course:404")).thenReturn(Optional.empty());

        assertThat(service.details("course:404")).isEmpty();
        verify(graph, never()).prerequisites(any());
    }

    @Test
    void cleanDropsUnknownSemesterAndBlankValues() {
        CourseFilter f = CourseService.clean(new CourseFilter("  ", true, "Winter", " "));
        assertThat(f).isEqualTo(new CourseFilter(null, true, null, null));
        assertThat(CourseService.clean(new CourseFilter("x".repeat(500), false, "FALL", "program:54")))
                .satisfies(c -> {
                    assertThat(c.q()).hasSize(CourseService.MAX_QUERY_LENGTH);
                    assertThat(c.semester()).isEqualTo("fall");
                });
    }
}
