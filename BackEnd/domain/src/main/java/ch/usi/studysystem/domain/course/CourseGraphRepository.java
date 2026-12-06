package ch.usi.studysystem.domain.course;

import java.util.List;

/**
 * How courses depend on each other, answered by the graph (like an {@code ICourseGraph} in .NET).
 * Implemented on Neo4j by {@code dal/neo4j/Neo4jCourseGraphRepository}.
 */
public interface CourseGraphRepository {

    /** Every course that must be taken before {@code courseId}, directly or indirectly. Ordered by depth, then title. */
    List<CourseStep> prerequisites(String courseId);

    /** Every course that needs {@code courseId} first, directly or indirectly: what passing it unlocks. */
    List<CourseStep> unlocks(String courseId);
}
