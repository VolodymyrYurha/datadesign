package ch.usi.studysystem.dal.mongo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.db.MongoService.WriteResult;
import ch.usi.studysystem.domain.student.StudentRecord;
import ch.usi.studysystem.domain.student.StudentRecord.CourseEntry;
import ch.usi.studysystem.domain.student.StudentRecord.Membership;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Checks the shape of the write queries (they must be valid JSON with the guards in place), MongoService mocked. */
class MongoStudentWriteRepositoryTest {

    private final MongoService mongo = mock(MongoService.class);
    private final MongoStudentWriteRepository repo = new MongoStudentWriteRepository(mongo);
    private final ArgumentCaptor<String> filter = ArgumentCaptor.captor();
    private final ArgumentCaptor<String> update = ArgumentCaptor.captor();

    @Test
    void addCourseGuardsAgainstDoubleEnrolmentInTheFilter() {
        when(mongo.updateOne(eq("enrolCourse"), eq("students"), anyString(), anyString(), isNull()))
                .thenReturn(new WriteResult(1, 1));

        boolean ok = repo.addCourse("student:1", new CourseEntry("course:9", "Data \"Design\"", 6.0, "2026-fall", "enrolled", null));

        assertThat(ok).isTrue();
        verify(mongo).updateOne(eq("enrolCourse"), eq("students"), filter.capture(), update.capture(), isNull());
        Document f = Document.parse(filter.getValue());
        assertThat(f.get("courses.courseId", Document.class)).containsEntry("$ne", "course:9");
        Document u = Document.parse(update.getValue());
        Document pushed = u.get("$push", Document.class).get("courses", Document.class);
        assertThat(pushed.getString("title")).isEqualTo("Data \"Design\""); // escaped, not pasted
        assertThat(pushed.get("grade")).isNull();
    }

    @Test
    void setResultUsesArrayFilters() {
        when(mongo.updateOne(any(), any(), any(), any(), any())).thenReturn(new WriteResult(0, 0));
        ArgumentCaptor<String> arrayFilters = ArgumentCaptor.captor();

        assertThat(repo.setResult("student:1", "course:9", "passed", 4.75)).isFalse();

        verify(mongo).updateOne(eq("recordGrade"), eq("students"), filter.capture(), update.capture(), arrayFilters.capture());
        assertThat(Document.parse(update.getValue()).get("$set", Document.class))
                .containsEntry("courses.$[e].grade", 4.75)
                .containsEntry("courses.$[e].status", "passed");
        assertThat(Document.parse("{\"a\": " + arrayFilters.getValue() + "}").getList("a", Document.class))
                .singleElement().satisfies(d -> assertThat(d).containsEntry("e.courseId", "course:9"));
    }

    @Test
    void insertWritesAnEmptyCourseList() {
        repo.insert(new StudentRecord("student:9", "Anna", "Rossi", "anna.rossi@student.example", "26-000-001", 2026,
                new Membership("program:54", "Informatics", 2026, "active"), List.of()));

        ArgumentCaptor<String> doc = ArgumentCaptor.captor();
        verify(mongo).insertOne(eq("registerStudent"), eq("students"), doc.capture());
        Document d = Document.parse(doc.getValue());
        assertThat(d.getString("_id")).isEqualTo("student:9");
        assertThat(d.getInteger("startYear")).isEqualTo(2026); // int, as the $jsonSchema requires
        assertThat(d.getList("courses", Object.class)).isEmpty();
        assertThat(d.get("program", Document.class).getString("status")).isEqualTo("active");
    }

    @Test
    void toRecordReadsTheStoredDocument() {
        StudentRecord r = MongoStudentWriteRepository.toRecord(Map.of(
                "_id", "student:1", "firstName", "Ada", "lastName", "Lovelace", "email", "a@b.c",
                "matriculationNumber", "24-911-111", "startYear", 2024,
                "program", Map.of("programId", "program:54", "name", "AI", "startYear", 2024, "status", "active"),
                "courses", List.of(Map.of("courseId", "course:9", "title", "DB", "ects", 6.0, "semester", "2024-fall",
                        "status", "passed", "grade", 5.0))));

        assertThat(r.program().programId()).isEqualTo("program:54");
        assertThat(r.course("course:9")).get().extracting(CourseEntry::grade).isEqualTo(5.0);
    }
}
