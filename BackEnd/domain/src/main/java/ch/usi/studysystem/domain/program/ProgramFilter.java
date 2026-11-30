package ch.usi.studysystem.domain.program;

/**
 * What the program list is filtered by. Every field is optional (null = no filter).
 *
 * @param q     text the name must contain (case-insensitive)
 * @param level {@code bachelor} or {@code master}
 */
public record ProgramFilter(String q, String level) {

    public static ProgramFilter none() {
        return new ProgramFilter(null, null);
    }
}
