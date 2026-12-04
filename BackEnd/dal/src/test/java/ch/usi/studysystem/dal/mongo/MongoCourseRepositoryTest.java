package ch.usi.studysystem.dal.mongo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import ch.usi.studysystem.domain.course.Course;
import ch.usi.studysystem.domain.course.CourseFilter;
import ch.usi.studysystem.domain.course.CourseStats;
import ch.usi.studysystem.domain.db.MongoService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Checks the pipelines the repository sends and the mapping back, with MongoService mocked. */
class MongoCourseRepositoryTest {

    private final MongoService mongo = mock(MongoService.class);
    private final MongoCourseRepository repo = new MongoCourseRepository(mongo);

    private static final Map<String, Object> DOC = Map.of(
            "_id", "course:1", "title", "Data Design and Modeling", "semester", "fall", "ects", 6.0, "language", "en",
            "professors", List.of(Map.of("professorId", "prof:1", "name", "Marco Brambilla", "role", "director")),
            "programs", List.of(Map.of("programId", "program:54", "name", "MSc AI", "type", "elective", "studyYear", 1)),
            "prerequisites", List.of(Map.of("courseId", "course:2", "title", "Databases")),
            "_programDocs", List.of(Map.of("_id", "program:54", "level", "master")),
            "_professorDocs", List.of(Map.of("_id", "prof:1", "position", "Full Professor")));

    private String pipelineFor(CourseFilter filter, SortRequest sort) {
        when(mongo.aggregate(eq("courses"), anyString())).thenReturn(List.of());
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);
        repo.search(filter, PageRequest.of(null, null), sort);
        verify(mongo).aggregate(eq("courses"), pipeline.capture());
        return pipeline.getValue();
    }

    @Test
    void severalProgramsMatchAnyOfThem() {
        String p = pipelineFor(new CourseFilter(null, false, null, "program:54, program:55"), SortRequest.defaults());
        assertThat(p).contains("\"programs.programId\": { \"$in\": [ \"program:54\", \"program:55\" ] }");
    }

    @Test
    void mapsDocumentWithJoinedProgramLevel() {
        when(mongo.aggregate(eq("courses"), anyString())).thenReturn(List.of(DOC));

        Course c = repo.findById("course:1").orElseThrow();

        assertThat(c.title()).isEqualTo("Data Design and Modeling");
        assertThat(c.professors()).containsExactly(new Course.Teacher("prof:1", "Marco Brambilla", "director", "Full Professor"));
        assertThat(c.programs()).containsExactly(new Course.ProgramLink("program:54", "MSc AI", "master", "elective", 1));
        assertThat(c.prerequisites()).containsExactly(new Course.CourseRef("course:2", "Databases"));
    }

    @Test
    void detailsJoinsProgramsWithLookup() {
        when(mongo.aggregate(eq("courses"), anyString())).thenReturn(List.of());
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);

        assertThat(repo.findById("course:1")).isEmpty();

        verify(mongo).aggregate(eq("courses"), pipeline.capture());
        assertThat(pipeline.getValue()).contains("\"$lookup\"", "\"from\": \"programs\"", "\"from\": \"professors\"", "\"_id\": \"course:1\"");
    }

    @Test
    void emptyFilterMatchesEverything() {
        assertThat(pipelineFor(CourseFilter.none(), SortRequest.defaults())).contains("{ \"$match\": {} }");
    }

    @Test
    void filtersBySemesterProgramAndTitle() {
        String p = pipelineFor(new CourseFilter("data", false, "fall", "program:54"), SortRequest.defaults());
        assertThat(p).contains("\"semester\": \"fall\"", "\"programs.programId\": \"program:54\"", "\"title\": { \"$regex\": \"\\\\Qdata\\\\E\"");
    }

    @Test
    void fullTextUsesTextIndex() {
        String p = pipelineFor(new CourseFilter("neural networks", true, null, null), SortRequest.defaults());
        assertThat(p).contains("\"$text\": { \"$search\": \"neural networks\" }").doesNotContain("$regex");
    }

    @Test
    void searchEscapesUserInput() {
        String p = pipelineFor(new CourseFilter("x\" }, \"$where\": \"1", true, "fall\"}", null), SortRequest.defaults());
        assertThat(p).doesNotContain("\"$where\": \"1").contains("\\\"");
    }

    @Test
    void unknownSortFieldFallsBackToTitle() {
        assertThat(pipelineFor(CourseFilter.none(), SortRequest.of("$where", "desc")))
                .contains("{ \"$sort\": { \"_sortTitle\": -1, \"_id\": 1 } }");
        assertThat(MongoCourseRepository.sortStage(SortRequest.of("ects", "asc"))).startsWith("{ \"ects\": 1");
    }

    @Test
    void searchReadsPageAndTotal() {
        when(mongo.aggregate(eq("courses"), anyString()))
                .thenReturn(List.of(Map.of("items", List.of(DOC), "total", List.of(Map.of("n", 135)))));

        Page<Course> page = repo.search(CourseFilter.none(), new PageRequest(2, 20), SortRequest.defaults());

        assertThat(page.items()).hasSize(1);
        assertThat(page.total()).isEqualTo(135);
        assertThat(page.totalPages()).isEqualTo(7);
    }

    @Test
    void statsGroupsByExactGrade() {
        when(mongo.aggregate(eq("students"), anyString())).thenReturn(List.of());
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);

        repo.stats("course:1");

        verify(mongo).aggregate(eq("students"), pipeline.capture());
        assertThat(pipeline.getValue()).contains("{ \"$group\": { \"_id\": \"$courses.grade\"").doesNotContain("$bucket");
    }

    @Test
    void statsReadsSummaryAndGrades() {
        when(mongo.aggregate(eq("students"), anyString())).thenReturn(List.of(Map.of(
                "summary", List.of(Map.of("students", 10, "passed", 7, "failed", 1, "enrolled", 2, "averageGrade", 4.8125)),
                "grades", List.of(Map.of("_id", 2.0, "n", 1), Map.of("_id", 4.25, "n", 3), Map.of("_id", 5.5, "n", 4)))));

        CourseStats s = repo.stats("course:1");

        assertThat(s.students()).isEqualTo(10);
        assertThat(s.passed()).isEqualTo(7);
        assertThat(s.averageGrade()).isEqualTo(4.81);
        assertThat(s.grades()).hasSize(3).last().isEqualTo(new CourseStats.GradeCount(5.5, 4));
    }

    @Test
    void statsOfCourseNobodyTookIsEmpty() {
        when(mongo.aggregate(eq("students"), anyString())).thenReturn(List.of(Map.of("summary", List.of(), "grades", List.of())));
        assertThat(repo.stats("course:1")).isEqualTo(CourseStats.empty());
    }
}
