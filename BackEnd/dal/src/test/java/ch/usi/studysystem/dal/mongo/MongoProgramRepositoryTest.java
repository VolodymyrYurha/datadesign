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
import ch.usi.studysystem.domain.course.CourseStats.GradeCount;
import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramCourse;
import ch.usi.studysystem.domain.program.ProgramFilter;
import ch.usi.studysystem.domain.program.ProgramStats;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Checks the pipelines the repository sends and the mapping back, with MongoService mocked. */
class MongoProgramRepositoryTest {

    private final MongoService mongo = mock(MongoService.class);
    private final MongoProgramRepository repo = new MongoProgramRepository(mongo);

    private static final Map<String, Object> DOC = Map.of(
            "_id", "program:54", "name", "Master of Science in Artificial Intelligence", "level", "master",
            "ects", 120, "durationSemesters", 4, "language", "en",
            "courseCount", 38, "compulsoryCount", 22, "electiveCount", 16, "studentCount", 142);

    private String capture(String collection, Runnable call) {
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);
        call.run();
        verify(mongo).aggregate(eq(collection), pipeline.capture());
        return pipeline.getValue();
    }

    private String searchPipeline(ProgramFilter filter, SortRequest sort) {
        when(mongo.aggregate(eq("programs"), anyString())).thenReturn(List.of());
        return capture("programs", () -> repo.search(filter, PageRequest.of(null, null), sort));
    }

    @Test
    void searchCountsCoursesAndJoinsStudents() {
        String p = searchPipeline(ProgramFilter.none(), SortRequest.defaults());
        assertThat(p).contains("{ \"$match\": {} }", "\"from\": \"students\"", "\"foreignField\": \"program.programId\"",
                "\"compulsoryCount\"", "\"$facet\"", "{ \"_sortName\": 1, \"_id\": 1 }");
    }

    @Test
    void filtersByLevelAndEscapedName() {
        String p = searchPipeline(new ProgramFilter("a.i", "master"), SortRequest.of("students", "desc"));
        assertThat(p).contains("\"level\": \"master\"", "\"name\": { \"$regex\": \"\\\\Qa.i\\\\E\"",
                "{ \"studentCount\": -1, \"_sortName\": 1, \"_id\": 1 }");
    }

    @Test
    void unknownSortFallsBackToName() {
        assertThat(MongoProgramRepository.sortStage(SortRequest.of("description; drop", "asc")))
                .isEqualTo("{ \"_sortName\": 1, \"_id\": 1 }");
    }

    @Test
    void mapsPageWithCounts() {
        Page<Program> page = MongoProgramRepository.toPage(
                Map.of("items", List.of(DOC), "total", List.of(Map.of("n", 1))), PageRequest.of(1, 20));

        assertThat(page.total()).isEqualTo(1);
        Program p = page.items().getFirst();
        assertThat(p.courseCount()).isEqualTo(38);
        assertThat(p.compulsoryCount()).isEqualTo(22);
        assertThat(p.studentCount()).isEqualTo(142L);
        assertThat(p.description()).isNull();
    }

    @Test
    void descriptionLosesTheScrapedFooter() {
        assertThat(MongoProgramRepository.cleanDescription("Great program.\nLinks\nWebsite\nVia Buffi 13"))
                .isEqualTo("Great program.");
        assertThat(MongoProgramRepository.cleanDescription("Offered in\nLugano\n, with\nIDSIA\n (\nSUPSI\n).")).isEqualTo("Offered in Lugano, with IDSIA (SUPSI).");
        assertThat(MongoProgramRepository.cleanDescription(null)).isNull();
    }

    @Test
    void curriculumReadsFromTheCoursesSide() {
        when(mongo.aggregate(eq("courses"), anyString())).thenReturn(List.of(Map.of(
                "courseId", "course:1", "title", "DDM", "type", "elective", "studyYear", 1,
                "semester", "fall", "ects", 6.0, "language", "en")));

        List<ProgramCourse> courses = repo.curriculum("program:54");

        assertThat(courses).containsExactly(new ProgramCourse("course:1", "DDM", "elective", 1, "fall", 6.0, "en"));
        String p = capture("courses", () -> { });
        assertThat(p).contains("{ \"$unwind\": \"$programs\" }", "\"programs.programId\": \"program:54\"");
    }

    @Test
    void statsMapsFacets() {
        when(mongo.aggregate(eq("students"), anyString())).thenReturn(List.of(Map.of(
                "summary", List.of(Map.of("students", 10, "active", 7, "graduated", 3)),
                "results", List.of(Map.of("passed", 40, "failed", 5, "averageGrade", 4.6666)),
                "grades", List.of(Map.of("_id", 4.5, "n", 12)),
                "cohorts", List.of(Map.of("_id", 2024, "n", 6), Map.of("_id", 2025, "n", 4)))));

        ProgramStats s = repo.stats("program:54");

        assertThat(s.students()).isEqualTo(10);
        assertThat(s.active()).isEqualTo(7);
        assertThat(s.passed()).isEqualTo(40);
        assertThat(s.averageGrade()).isEqualTo(4.67);
        assertThat(s.grades()).containsExactly(new GradeCount(4.5, 12));
        assertThat(s.cohorts()).containsExactly(new ProgramStats.Cohort(2024, 6), new ProgramStats.Cohort(2025, 4));
    }

    @Test
    void statsOfProgramWithoutStudentsIsEmpty() {
        when(mongo.aggregate(eq("students"), anyString())).thenReturn(List.of(Map.of("summary", List.of())));
        assertThat(repo.stats("program:1")).isEqualTo(ProgramStats.empty());
    }
}
