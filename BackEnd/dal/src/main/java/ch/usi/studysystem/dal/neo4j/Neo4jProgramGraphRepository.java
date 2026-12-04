package ch.usi.studysystem.dal.neo4j;

import ch.usi.studysystem.domain.db.Neo4jService;
import ch.usi.studysystem.domain.program.ProgramGraphRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

/**
 * {@link ProgramGraphRepository} on Neo4j: {@code (:Program)-[:INCLUDES]->(:Course)}, with
 * {@code (:Professor)-[:TEACHES]->(:Course)} and {@code (:Course)-[:REQUIRES]->(:Course)} around it.
 *
 * <p>Same rules as {@link Neo4jCourseGraphRepository}: constant Cypher, every outside value a {@code $parameter},
 * and every query goes through {@link Neo4jService} (timed, logged, shown in the query inspector).
 *
 * <p>These are the kind of questions a graph answers in one pattern, where MongoDB would need several
 * {@code $lookup}s: "who teaches in this program", "which programs share courses with it".
 */
@Repository
public class Neo4jProgramGraphRepository implements ProgramGraphRepository {

    /**
     * Prerequisite structure of the program: every REQUIRES edge out of one of its courses. The
     * {@code OPTIONAL MATCH} checks whether the required course is in the same program.
     */
    static final String PREREQUISITES = """
            MATCH (p:Program {id: $id})-[:INCLUDES]->(c:Course)-[:REQUIRES]->(r:Course)
            OPTIONAL MATCH (p)-[inc:INCLUDES]->(r)
            RETURN c.id AS courseId, c.name AS title, r.id AS requiresId, r.name AS requiresTitle,
                   inc IS NOT NULL AS inProgram
            ORDER BY title, requiresTitle""";

    /** Teaching staff of the program: a two-hop pattern Program -> Course <- Professor, grouped per professor. */
    static final String PROFESSORS = """
            MATCH (p:Program {id: $id})-[:INCLUDES]->(c:Course)<-[t:TEACHES]-(prof:Professor)
            RETURN prof.id AS professorId, prof.name AS name, count(DISTINCT c) AS courses,
                   collect(DISTINCT t.role) AS roles
            ORDER BY courses DESC, name""";

    /** Programs that share courses with this one: Program -> Course <- other Program. */
    static final String OVERLAPS = """
            MATCH (p:Program {id: $id})-[:INCLUDES]->(c:Course)<-[:INCLUDES]-(o:Program)
            WHERE o <> p
            RETURN o.id AS programId, o.name AS name, count(DISTINCT c) AS sharedCourses
            ORDER BY sharedCourses DESC, name""";

    private final Neo4jService neo4j;

    public Neo4jProgramGraphRepository(Neo4jService neo4j) {
        this.neo4j = neo4j;
    }

    @Override
    public List<ProgramPrerequisite> prerequisites(String programId) {
        return neo4j.query(PREREQUISITES, Map.of("id", programId)).stream()
                .map(r -> new ProgramPrerequisite(
                        (String) r.get("courseId"),
                        (String) r.get("title"),
                        (String) r.get("requiresId"),
                        (String) r.get("requiresTitle"),
                        Boolean.TRUE.equals(r.get("inProgram"))))
                .toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<ProgramProfessor> professors(String programId) {
        return neo4j.query(PROFESSORS, Map.of("id", programId)).stream()
                .map(r -> new ProgramProfessor(
                        (String) r.get("professorId"),
                        (String) r.get("name"),
                        ((Number) r.get("courses")).intValue(),
                        ((List<Object>) r.getOrDefault("roles", List.of())).stream().map(String::valueOf).sorted().toList()))
                .toList();
    }

    @Override
    public List<ProgramOverlap> overlaps(String programId) {
        return neo4j.query(OVERLAPS, Map.of("id", programId)).stream()
                .map(r -> new ProgramOverlap(
                        (String) r.get("programId"),
                        (String) r.get("name"),
                        ((Number) r.get("sharedCourses")).intValue()))
                .toList();
    }
}
