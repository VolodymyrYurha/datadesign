package ch.usi.studysystem.dal.neo4j;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.db.Neo4jService;
import ch.usi.studysystem.domain.student.StudentGraphRepository.Classmate;
import ch.usi.studysystem.domain.student.StudentGraphRepository.EligibleCourse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Checks that the id goes in as a parameter and that rows map to records, with Neo4jService mocked. */
class Neo4jStudentGraphRepositoryTest {

    private final Neo4jService neo4j = mock(Neo4jService.class);
    private final Neo4jStudentGraphRepository repo = new Neo4jStudentGraphRepository(neo4j);

    @Test
    void classmatesAreRankedBySharedCourses() {
        when(neo4j.query(eq(Neo4jStudentGraphRepository.CLASSMATES), eq(Map.of("id", "student:1", "limit", 5))))
                .thenReturn(List.of(Map.of("studentId", "student:2", "name", "Grace Hopper", "sharedCourses", 7L)));

        assertThat(repo.classmates("student:1", 5)).containsExactly(new Classmate("student:2", "Grace Hopper", 7));
        assertThat(Neo4jStudentGraphRepository.CLASSMATES).contains("WHERE o <> s", "$id", "$limit");
    }

    @Test
    void eligibleCoursesNeedAllPrerequisitesPassed() {
        when(neo4j.query(eq(Neo4jStudentGraphRepository.ELIGIBLE), eq(Map.of("id", "student:1"))))
                .thenReturn(List.of(Map.of("courseId", "course:9", "title", "Deep Learning", "type", "elective", "studyYear", 2L)));

        assertThat(repo.eligibleCourses("student:1"))
                .containsExactly(new EligibleCourse("course:9", "Deep Learning", "elective", 2));
        assertThat(Neo4jStudentGraphRepository.ELIGIBLE).contains("NOT EXISTS", "status: 'passed'", "$id");
    }
}
