package ch.usi.studysystem.domain.program;

/** A study program of the faculty, e.g. "Master of Science in Artificial Intelligence". Summary fields only. */
public record Program(String id, String name, String level, Integer ects, Integer durationSemesters, String language) {
}
