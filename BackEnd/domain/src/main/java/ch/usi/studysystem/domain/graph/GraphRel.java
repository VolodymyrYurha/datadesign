package ch.usi.studysystem.domain.graph;

import java.util.Arrays;
import java.util.Optional;

/**
 * The relationship types in Neo4j (see {@code DataBase-infrastructure/neo4j/REQUIREMENTS.md}).
 *
 * <p>Cypher cannot take a relationship type as a {@code $parameter} inside a pattern such as
 * {@code -[:TEACHES|REQUIRES*1..2]-}, so the repository writes the chosen types into the query text. They only
 * ever come from this enum (an allow-list), so a request cannot inject anything. Same idea as {@code SortRequest}.
 */
public enum GraphRel {
    /** (Program)-[:INCLUDES {type, studyYear}]->(Course) */
    INCLUDES,
    /** (Professor)-[:TEACHES {role}]->(Course) */
    TEACHES,
    /** (Course)-[:REQUIRES]->(Course) */
    REQUIRES,
    /** (Student)-[:ENROLLED_IN {startYear, status}]->(Program) */
    ENROLLED_IN,
    /** (Student)-[:TOOK {semester, status, grade}]->(Course) */
    TOOK;

    public static Optional<GraphRel> parse(String name) {
        return Arrays.stream(values()).filter(r -> r.name().equalsIgnoreCase(name == null ? "" : name.strip())).findFirst();
    }
}
