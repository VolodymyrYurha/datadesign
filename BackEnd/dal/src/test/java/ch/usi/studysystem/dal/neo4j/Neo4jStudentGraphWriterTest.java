package ch.usi.studysystem.dal.neo4j;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.db.Neo4jService;
import ch.usi.studysystem.domain.student.StudentGraphWriter.MissingPrerequisite;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class Neo4jStudentGraphWriterTest {

    private final Neo4jService neo4j = mock(Neo4jService.class);
    private final Neo4jStudentGraphWriter writer = new Neo4jStudentGraphWriter(neo4j);

    @Test
    void createStudentReportsAMissingProgramNode() {
        when(neo4j.write(eq("insertStudentNode"), eq(Neo4jStudentGraphWriter.CREATE_STUDENT),
                eq(Map.of("id", "student:9", "name", "Anna Rossi", "programId", "program:54", "startYear", 2026))))
                .thenReturn(List.of(Map.of("n", 0L)));

        assertThat(writer.createStudent("student:9", "Anna Rossi", "program:54", 2026)).isFalse();
        assertThat(Neo4jStudentGraphWriter.CREATE_STUDENT).contains("MATCH (p:Program", "MERGE (s:Student", "ENROLLED_IN");
    }

    @Test
    void tookIsMergedOncePerStudentAndCourse() {
        Map<String, Object> params = new HashMap<>(Map.of("studentId", "student:1", "courseId", "course:9", "semester", "2026-fall"));
        when(neo4j.write(eq("mergeTook"), eq(Neo4jStudentGraphWriter.ADD_TOOK), eq(params))).thenReturn(List.of(Map.of("n", 1L)));

        assertThat(writer.addTook("student:1", "course:9", "2026-fall")).isTrue();
        assertThat(Neo4jStudentGraphWriter.ADD_TOOK).contains("MERGE (s)-[t:TOOK]->(c)", "t.semester = $semester");
    }

    @Test
    void gradeMayBeNullInACompensation() {
        Map<String, Object> params = new HashMap<>(Map.of("studentId", "student:1", "courseId", "course:9", "status", "enrolled"));
        params.put("grade", null);
        when(neo4j.write(eq("setTookGrade"), eq(Neo4jStudentGraphWriter.SET_TOOK_RESULT), eq(params)))
                .thenReturn(List.of(Map.of("n", 1L)));

        assertThat(writer.setTookResult("student:1", "course:9", "enrolled", null)).isTrue();
    }

    @Test
    void missingPrerequisitesMapToRecords() {
        when(neo4j.query(eq(Neo4jStudentGraphWriter.MISSING_PREREQUISITES),
                eq(Map.of("studentId", "student:1", "courseId", "course:9"))))
                .thenReturn(List.of(Map.of("courseId", "course:1", "title", "Programming Fundamentals 1")));

        assertThat(writer.missingPrerequisites("student:1", "course:9"))
                .containsExactly(new MissingPrerequisite("course:1", "Programming Fundamentals 1"));
        assertThat(Neo4jStudentGraphWriter.MISSING_PREREQUISITES).contains("NOT EXISTS", "status: 'passed'");
    }
}
