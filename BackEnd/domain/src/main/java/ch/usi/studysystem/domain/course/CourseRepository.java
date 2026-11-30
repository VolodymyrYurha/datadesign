package ch.usi.studysystem.domain.course;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import java.util.Optional;

/**
 * Course records (like an {@code ICourseRepository} in .NET). Implemented on MongoDB by
 * {@code dal/mongo/MongoCourseRepository}.
 */
public interface CourseRepository {

    /**
     * One page of courses matching the filter. Sort fields: {@code title} (default), {@code semester},
     * {@code ects}, {@code language}, {@code professors} (first professor's name).
     */
    Page<Course> search(CourseFilter filter, PageRequest page, SortRequest sort);

    /** The full record, with each program's level joined in. */
    Optional<Course> findById(String id);

    /** Pass rate, average grade and grade distribution of a course. */
    CourseStats stats(String id);
}
