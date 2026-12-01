package ch.usi.studysystem.domain.student;

/**
 * What the student list is filtered by. Every field is optional (null = no filter).
 *
 * @param q         text the name or matriculation number must contain (case-insensitive)
 * @param programId only students of this program, e.g. {@code program:54}
 * @param status    {@code active} or {@code graduated}
 */
public record StudentFilter(String q, String programId, String status) {

    public static StudentFilter none() {
        return new StudentFilter(null, null, null);
    }
}
