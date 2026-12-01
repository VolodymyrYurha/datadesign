package ch.usi.studysystem.domain.course;

import java.util.List;

/**
 * One course in a prerequisite chain, found by walking {@code REQUIRES} edges in Neo4j.
 *
 * @param depth how many {@code REQUIRES} hops away from the starting course (1 = direct). If a course can be
 *              reached in several ways, the shortest one counts.
 * @param links ids of the chain courses this one is directly connected to, one hop closer to the start.
 *              For prerequisites: the courses that require it. For unlocks: the courses it requires.
 *              Enough to draw the chain as a graph instead of a straight line.
 */
public record CourseStep(String id, String title, int depth, List<String> links) {
}
