package ch.usi.studysystem.domain.program;

import java.util.List;

/** Study programs (MongoDB {@code programs} collection). */
public interface ProgramRepository {

    /** All programs, bachelor first, then by name. There are only a handful, so no paging. */
    List<Program> findAll();
}
