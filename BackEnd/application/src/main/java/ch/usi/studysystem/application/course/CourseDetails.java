package ch.usi.studysystem.application.course;

import ch.usi.studysystem.domain.course.Course;
import ch.usi.studysystem.domain.course.CourseStats;
import ch.usi.studysystem.domain.course.CourseStep;
import java.util.List;

/**
 * Everything the course page shows, put together from both databases in one response
 * (a read model / view model in .NET terms):
 *
 * @param course        the record from MongoDB
 * @param prerequisites the full chain before it, from Neo4j
 * @param unlocks       the courses it leads to, from Neo4j
 * @param stats         how students did, aggregated in MongoDB
 */
public record CourseDetails(Course course, List<CourseStep> prerequisites, List<CourseStep> unlocks, CourseStats stats) {
}
