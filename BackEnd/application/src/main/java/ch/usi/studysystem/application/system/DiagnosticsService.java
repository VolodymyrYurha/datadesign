package ch.usi.studysystem.application.system;

import ch.usi.studysystem.application.common.ApplicationException;
import ch.usi.studysystem.domain.db.MongoService;
import ch.usi.studysystem.domain.db.Neo4jService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Demo calls that end in a known HTTP status, to fill the query logs (Logs page, Kibana) with every kind of request.
 * Each one runs real queries first, so the log entry also has spans.
 */
@Service
public class DiagnosticsService {

    /** Valid Cypher with a typo in the last clause: Neo4j rejects it with a syntax error. */
    static final String BROKEN_CYPHER = "MATCH (s:Student) RETURN count(s) AS students ORDR BY students";

    private final MongoService mongo;
    private final Neo4jService neo4j;

    public DiagnosticsService(MongoService mongo, Neo4jService neo4j) {
        this.mongo = mongo;
        this.neo4j = neo4j;
    }

    /** 200: counts students in both stores. */
    public Map<String, Object> ok() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mongoStudents", mongo.count("students", "{}"));
        out.put("neo4jStudents", neo4j.query("MATCH (s:Student) RETURN count(s) AS n").getFirst().get("n"));
        return out;
    }

    /** 400: reads a student, then refuses the request as invalid. */
    public void badRequest() {
        mongo.count("students", "{ \"_id\": \"student:1\" }");
        throw new ApplicationException.Invalid("DEMO_BAD_REQUEST", "Demo 400: this request is refused on purpose");
    }

    /** 500: sends broken Cypher, so the Neo4j span carries the database error. */
    public void serverError() {
        neo4j.query(BROKEN_CYPHER);
        throw new IllegalStateException("Demo 500: the broken query above should have failed already");
    }
}
