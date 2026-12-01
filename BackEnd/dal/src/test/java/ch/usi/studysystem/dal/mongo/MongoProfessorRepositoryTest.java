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
import ch.usi.studysystem.domain.professor.Professor;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Checks the query the repository sends and the mapping back, with MongoService mocked. */
class MongoProfessorRepositoryTest {

    private final MongoService mongo = mock(MongoService.class);
    private final MongoProfessorRepository repo = new MongoProfessorRepository(mongo);

    private static final Map<String, Object> DOC = Map.of(
            "_id", "prof:1", "firstName", "Monica", "lastName", "Landoni", "position", "Professor",
            "courses", List.of(Map.of("courseId", "course:9", "title", "UX Design", "role", "director")));

    @Test
    void mapsDocumentToDomainModel() {
        when(mongo.find(eq("professors"), anyString())).thenReturn(List.of(DOC));

        Professor p = repo.findById("prof:1").orElseThrow();

        assertThat(p.fullName()).isEqualTo("Monica Landoni");
        assertThat(p.courses()).containsExactly(new Professor.TaughtCourse("course:9", "UX Design", "director"));
    }

    @Test
    void searchEscapesUserInput() {
        when(mongo.aggregate(eq("professors"), anyString())).thenReturn(List.of());
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);

        repo.search("o\"} ], \"$where\": \"x", PageRequest.of(null, null), SortRequest.defaults());

        verify(mongo).aggregate(eq("professors"), pipeline.capture());
        assertThat(pipeline.getValue()).doesNotContain("\"$where\": \"x").contains("\\\"");
    }

    @Test
    void emptySearchMatchesEverything() {
        when(mongo.aggregate(eq("professors"), anyString())).thenReturn(List.of());
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);

        repo.search(" ", PageRequest.of(null, null), SortRequest.defaults());

        verify(mongo).aggregate(eq("professors"), pipeline.capture());
        assertThat(pipeline.getValue()).contains("{ \"$match\": {} }");
    }

    @Test
    void searchSkipsToTheRequestedPageAndReadsTheTotal() {
        when(mongo.aggregate(eq("professors"), anyString()))
                .thenReturn(List.of(Map.of("items", List.of(DOC), "total", List.of(Map.of("n", 41)))));
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);

        Page<Professor> page = repo.search(null, new PageRequest(3, 20), SortRequest.defaults());

        verify(mongo).aggregate(eq("professors"), pipeline.capture());
        assertThat(pipeline.getValue()).contains("{ \"$skip\": 40 }", "{ \"$limit\": 20 }");
        assertThat(page.items()).hasSize(1);
        assertThat(page.total()).isEqualTo(41);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    void pageRequestClampsBadInput() {
        assertThat(new PageRequest(0, 5000)).isEqualTo(new PageRequest(1, PageRequest.MAX_SIZE));
        assertThat(PageRequest.of(null, -3).size()).isEqualTo(PageRequest.DEFAULT_SIZE);
    }

    @Test
    void sizeZeroReturnsAllRowsOnOnePage() {
        when(mongo.aggregate(eq("professors"), anyString()))
                .thenReturn(List.of(Map.of("items", List.of(DOC, DOC), "total", List.of(Map.of("n", 2)))));
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);

        Page<Professor> page = repo.search(null, new PageRequest(4, PageRequest.ALL), SortRequest.defaults());

        verify(mongo).aggregate(eq("professors"), pipeline.capture());
        assertThat(pipeline.getValue()).doesNotContain("$limit");
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(PageRequest.ALL);
        assertThat(page.totalPages()).isEqualTo(1);
    }

    @Test
    void sortsByNameByDefaultAndOnlyByKnownFields() {
        assertThat(MongoProfessorRepository.sortStage(SortRequest.defaults())).contains("\"_sortName\": 1");
        assertThat(MongoProfessorRepository.sortStage(SortRequest.of("courses", "desc"))).startsWith("{ \"_courseCount\": -1");
        assertThat(MongoProfessorRepository.sortStage(SortRequest.of("Position", "asc"))).startsWith("{ \"_sortPosition\": 1");
        assertThat(MongoProfessorRepository.sortStage(SortRequest.of("$where", "desc"))).startsWith("{ \"_sortName\": -1");
    }

    @Test
    void positionSortUsesSeniorityLadder() {
        when(mongo.aggregate(eq("professors"), anyString())).thenReturn(List.of());
        ArgumentCaptor<String> pipeline = ArgumentCaptor.forClass(String.class);

        repo.search(null, PageRequest.of(null, null), SortRequest.of("position", "desc"));

        verify(mongo).aggregate(eq("professors"), pipeline.capture());
        assertThat(pipeline.getValue()).contains("\"$switch\"", "\"then\": 7", "{ \"_sortPosition\": -1");
    }
}
