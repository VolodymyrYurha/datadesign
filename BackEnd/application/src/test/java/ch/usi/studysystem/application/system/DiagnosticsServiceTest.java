package ch.usi.studysystem.application.system;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.application.common.ApplicationException;
import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.db.Neo4jService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DiagnosticsServiceTest {

    private final MongoService mongo = mock(MongoService.class);
    private final Neo4jService neo4j = mock(Neo4jService.class);
    private final DiagnosticsService service = new DiagnosticsService(mongo, neo4j);

    @Test
    void okCountsBothStores() {
        when(mongo.count("students", "{}")).thenReturn(600L);
        when(neo4j.query(anyString())).thenReturn(List.of(Map.of("n", 600L)));

        assertThat(service.ok()).containsEntry("mongoStudents", 600L).containsEntry("neo4jStudents", 600L);
    }

    @Test
    void badRequestIsA400() {
        assertThatThrownBy(service::badRequest).isInstanceOf(ApplicationException.Invalid.class);
    }

    @Test
    void serverErrorIsNotABusinessError() {
        when(neo4j.query(DiagnosticsService.BROKEN_CYPHER)).thenThrow(new IllegalArgumentException("Invalid input 'ORDR'"));

        assertThatThrownBy(service::serverError)
                .isNotInstanceOf(ApplicationException.class)
                .hasMessageContaining("ORDR");
    }
}
