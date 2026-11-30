package ch.usi.studysystem.domain.professor;

import ch.usi.studysystem.domain.common.Page;
import ch.usi.studysystem.domain.common.PageRequest;
import ch.usi.studysystem.domain.common.SortRequest;
import java.util.Optional;

/**
 * Where professors come from (like an {@code IProfessorRepository} in .NET). The application layer
 * only sees this interface; {@code dal/mongo/MongoProfessorRepository} implements it on MongoDB.
 */
public interface ProfessorRepository {

    /**
     * Professors, or only those whose first or last name contains {@code name}, one page at a time.
     * Sort fields: {@code name} (default, first then last name), {@code position}, {@code courses}.
     * {@link Page#total()} counts all matches, not just this page.
     */
    Page<Professor> search(String name, PageRequest page, SortRequest sort);

    Optional<Professor> findById(String id);
}
