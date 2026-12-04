package ch.usi.studysystem.application.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.usi.studysystem.domain.db.Compensation;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CrossStoreTest {

    private final List<String> undone = new ArrayList<>();

    @Test
    void successfulGraphStepDoesNotCompensate() {
        CrossStore.graphStep("enrolCourse", () -> true, () -> undone.add("undo"));

        assertThat(undone).isEmpty();
    }

    @Test
    void failingGraphStepRunsTheUndoLabelledAsCompensation() {
        assertThatThrownBy(() -> CrossStore.graphStep("enrolCourse",
                () -> {
                    throw new IllegalStateException("neo4j down");
                },
                () -> undone.add(Compensation.label("unenrolCourse"))))
                .isInstanceOfSatisfying(CrossStoreWriteException.class, e -> {
                    assertThat(e.compensated()).isTrue();
                    assertThat(e.code()).isEqualTo("CROSS_STORE_ROLLED_BACK");
                    assertThat(e.getMessage()).contains("neo4j down", "rolled back");
                });
        // The Mongo undo ran, and its span would be logged as compensate:enrolCourse.
        assertThat(undone).containsExactly("compensate:enrolCourse");
        assertThat(Compensation.label("find")).isEqualTo("find"); // label is reset afterwards
    }

    @Test
    void missingNodeCountsAsFailure() {
        assertThatThrownBy(() -> CrossStore.graphStep("registerStudent", () -> false, () -> undone.add("undo")))
                .isInstanceOf(CrossStoreWriteException.class)
                .hasMessageContaining("out of sync");
        assertThat(undone).containsExactly("undo");
    }

    @Test
    void failedUndoReportsInconsistency() {
        assertThatThrownBy(() -> CrossStore.graphStep("deleteStudent",
                () -> {
                    throw new IllegalStateException("neo4j down");
                },
                () -> {
                    throw new IllegalStateException("mongo down too");
                }))
                .isInstanceOfSatisfying(CrossStoreWriteException.class, e -> {
                    assertThat(e.compensated()).isFalse();
                    assertThat(e.code()).isEqualTo("CROSS_STORE_INCONSISTENT");
                    assertThat(e.getCause().getSuppressed()).hasSize(1);
                });
    }
}
