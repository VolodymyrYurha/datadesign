package ch.usi.studysystem.application.logs;

import static org.assertj.core.api.Assertions.assertThat;

import ch.usi.studysystem.domain.logs.LogFilter;
import java.util.List;
import org.junit.jupiter.api.Test;

class LogServiceTest {

    @Test
    void dropsUnknownValuesAndBlankText() {
        LogFilter f = LogService.clean(new LogFilter("  ", List.of("oops"), List.of("redis"), 0L, -5, null, null));

        assertThat(f).isEqualTo(LogFilter.none());
    }

    @Test
    void keepsValidValuesAndCapsLongText() {
        LogFilter f = LogService.clean(new LogFilter(" " + "a".repeat(500) + " ", List.of("server_error", "client_error", "server_error", "bogus"), List.of("neo4j"), 100L, 999_999_999, List.of(" get", "POST", "TRACE", "post"), null));

        assertThat(f.text()).hasSize(LogService.MAX_TEXT_LENGTH);
        assertThat(f.outcomes()).containsExactly("server_error", "client_error");
        assertThat(f.dbs()).containsExactly("neo4j");
        assertThat(f.minDuration()).isEqualTo(100L);
        assertThat(f.sinceMinutes()).isEqualTo(LogService.MAX_MINUTES);
        assertThat(f.methods()).containsExactly("GET", "POST");
    }
}
