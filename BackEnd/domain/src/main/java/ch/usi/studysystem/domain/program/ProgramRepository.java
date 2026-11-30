package ch.usi.studysystem.domain.program;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import java.util.List;
import java.util.Optional;

/**
 * Program records (like an {@code IProgramRepository} in .NET). Implemented on MongoDB by
 * {@code dal/mongo/MongoProgramRepository}.
 */
public interface ProgramRepository {

    /**
     * One page of programs with their course and student counts. Sort fields: {@code name} (default),
     * {@code level}, {@code ects}, {@code duration}, {@code courses}, {@code students}.
     */
    Page<Program> search(ProgramFilter filter, PageRequest page, SortRequest sort);

    /** The full record, with the description and the course counts. */
    Optional<Program> findById(String id);

    /** Every course of the program with how it is included and its semester, ECTS and language. */
    List<ProgramCourse> curriculum(String id);

    /** Students, results and cohorts of the program. */
    ProgramStats stats(String id);
}
