package ch.usi.studysystem.domain.graph;

import java.util.Arrays;
import java.util.Optional;

/**
 * The node labels in Neo4j. Every id carries its label as a prefix ({@code course:35278803}, {@code prof:...},
 * {@code program:54}, {@code student:1}), so the label of any id is known without a query.
 *
 * <p>Like a C# enum used as an allow-list: a label name only reaches a Cypher string through this enum, never
 * from the request directly.
 */
public enum GraphLabel {
    Course("course:"),
    Professor("prof:"),
    Program("program:"),
    Student("student:");

    private final String idPrefix;

    GraphLabel(String idPrefix) {
        this.idPrefix = idPrefix;
    }

    public String idPrefix() {
        return idPrefix;
    }

    /** "course:35278803" -> Course; an unknown prefix -> empty. */
    public static Optional<GraphLabel> ofId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(l -> id.startsWith(l.idPrefix)).findFirst();
    }

    /** "course" / "Course" -> Course; anything else -> empty. */
    public static Optional<GraphLabel> parse(String name) {
        return Arrays.stream(values()).filter(l -> l.name().equalsIgnoreCase(name == null ? "" : name.strip())).findFirst();
    }
}
