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
import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.student.Student;
import ch.usi.studysystem.domain.student.StudentFilter;
import ch.usi.studysystem.domain.student.StudentRepository.SemesterSummary;
import ch.usi.studysystem.domain.student.StudentRepository.TranscriptEntry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Checks the pipelines the repository sends and the mapping back, with MongoService mocked. */
class MongoStudentRepositoryTest {

    private final MongoService mongo = mock(MongoService.class);
    private final MongoStudentRepository repo = new MongoStudentRepository(mongo);

    private String capture(String collection, Runnable call) {
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);
        call.run();
        verify(mongo).aggregate(eq(collection), pipeline.capture());
        return pipeline.getValue();
    }

    private String searchPipeline(StudentFilter filter, SortRequest sort) {
        when(mongo.aggregate(eq("students"), anyString())).thenReturn(List.of());
        return capture("students", () -> repo.search(filter, PageRequest.of(null, null), sort));
    }

    @Test
    void searchComputesFiguresAndJoinsProgram() {
        String p = searchPipeline(StudentFilter.none(), SortRequest.defaults());
        assertThat(p).contains("\"from\": \"programs\"", "\"$filter\"", "\"ectsPassed\": { \"$sum\": \"$_passed.ects\" }",
                "\"$avg\": \"$courses.grade\"", "\"$facet\"", "{ \"_sortName\": 1, \"_id\": 1 }");
    }

    @Test
    void filtersAreEscapedAndMatchNameOrMatriculation() {
        String p = searchPipeline(new StudentFilter("a.b", "program:54", "active"), SortRequest.of("ects", "desc"));
        assertThat(p).contains("\"program.programId\": \"program:54\"", "\"program.status\": \"active\"",
                "\"_fullName\": { \"$regex\": \"\\\\Qa.b\\\\E\"", "\"matriculationNumber\": { \"$regex\"",
                "{ \"ectsPassed\": -1, \"_sortName\": 1, \"_id\": 1 }");
    }

    @Test
    void severalProgramIdsBecomeAnInMatch() {
        String p = searchPipeline(new StudentFilter(null, "program:30, program:22", null), SortRequest.defaults());
        assertThat(p).contains("\"program.programId\": { \"$in\": [ \"program:30\", \"program:22\" ] }");
    }

    @Test
    void unknownSortFieldFallsBackToName() {
        assertThat(searchPipeline(StudentFilter.none(), SortRequest.of("password", "asc")))
                .contains("{ \"_sortName\": 1, \"_id\": 1 }");
    }

    @Test
    void searchMapsItemsAndTotal() {
        Map<String, Object> doc = new java.util.HashMap<>();
        doc.put("_id", "student:1");
        doc.put("firstName", "Ada");
        doc.put("lastName", "Lovelace");
        doc.put("matriculationNumber", "24-111-222");
        doc.put("startYear", 2024);
        doc.put("programId", "program:54");
        doc.put("programName", "MSc AI");
        doc.put("programStatus", "active");
        doc.put("programEcts", 120);
        doc.put("ectsPassed", 30.0);
        doc.put("ectsEnrolled", 12.0);
        doc.put("averageGrade", 5.1);
        doc.put("coursesTaken", 6);
        doc.put("coursesPassed", 5);
        doc.put("coursesFailed", 0);
        when(mongo.aggregate(eq("students"), anyString()))
                .thenReturn(List.of(Map.of("items", List.of(doc), "total", List.of(Map.of("n", 1)))));

        Page<Student> page = repo.search(StudentFilter.none(), PageRequest.of(null, null), SortRequest.defaults());

        assertThat(page.total()).isEqualTo(1);
        assertThat(page.items()).singleElement().satisfies(s -> {
            assertThat(s.fullName()).isEqualTo("Ada Lovelace");
            assertThat(s.ectsPassed()).isEqualTo(30.0);
            assertThat(s.programEcts()).isEqualTo(120);
        });
    }

    @Test
    void transcriptUnwindsTheEmbeddedCourses() {
        when(mongo.aggregate(eq("students"), anyString())).thenReturn(List.of(
                Map.of("courseId", "course:1", "title", "DDM", "ects", 6.0, "semester", "2025-fall", "status", "passed", "grade", 5.5),
                Map.of("courseId", "course:2", "title", "ML", "ects", 6.0, "semester", "2026-spring", "status", "enrolled")));
        List<TranscriptEntry> t = repo.transcript("student:\"1");
        assertThat(t).extracting(TranscriptEntry::grade).containsExactly(5.5, null);
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);
        verify(mongo).aggregate(eq("students"), pipeline.capture());
        assertThat(pipeline.getValue()).contains("\"$unwind\": \"$courses\"", "\"student:\\\"1\"");
    }

    @Test
    void semestersGroupResults() {
        when(mongo.aggregate(eq("students"), anyString())).thenReturn(List.of(
                Map.of("_id", "2025-fall", "courses", 5, "ectsPassed", 24.0, "averageGrade", 5.1666)));
        assertThat(repo.semesters("student:1"))
                .containsExactly(new SemesterSummary("2025-fall", 5, 24.0, 5.17));
    }
}
