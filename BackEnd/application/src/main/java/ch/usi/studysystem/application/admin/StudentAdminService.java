package ch.usi.studysystem.application.admin;

import ch.usi.studysystem.application.common.ApplicationException;
import ch.usi.studysystem.application.common.CrossStore;
import ch.usi.studysystem.domain.common.SequenceGenerator;
import ch.usi.studysystem.domain.db.DuplicateKeyException;
import ch.usi.studysystem.domain.program.Program;
import ch.usi.studysystem.domain.program.ProgramRepository;
import ch.usi.studysystem.domain.student.StudentGraphWriter;
import ch.usi.studysystem.domain.student.StudentRecord;
import ch.usi.studysystem.domain.student.StudentRecord.Membership;
import ch.usi.studysystem.domain.student.StudentWriteRepository;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Admin use cases for the student record: register (feature 1), update (2) and delete (3). Each one writes
 * MongoDB first and Neo4j second, with a compensation when Neo4j fails (see {@link CrossStore}).
 */
@Service
public class StudentAdminService {

    static final String STUDENT_COUNTER = "student";
    static final String EMAIL_DOMAIN = "@student.example";
    static final int MIN_START_YEAR = 2000;
    static final int MAX_ATTEMPTS = 5;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    /** Profile fields a PUT/PATCH may change; the others are fixed when the student is registered. */
    static final Set<String> EDITABLE = Set.of("firstName", "lastName", "email");
    static final Set<String> IMMUTABLE = Set.of("id", "matriculationNumber", "startYear");

    private final StudentWriteRepository students;
    private final StudentGraphWriter graph;
    private final ProgramRepository programs;
    private final SequenceGenerator sequences;
    private final Clock clock;
    private final AtomicBoolean counterSeeded = new AtomicBoolean();

    @Autowired
    public StudentAdminService(StudentWriteRepository students, StudentGraphWriter graph, ProgramRepository programs,
                               SequenceGenerator sequences) {
        this(students, graph, programs, sequences, Clock.systemUTC());
    }

    StudentAdminService(StudentWriteRepository students, StudentGraphWriter graph, ProgramRepository programs,
                        SequenceGenerator sequences, Clock clock) {
        this.students = students;
        this.graph = graph;
        this.programs = programs;
        this.sequences = sequences;
        this.clock = clock;
    }

    /** The stored record. */
    public StudentRecord get(String id) {
        return students.find(id).orElseThrow(() -> new ApplicationException.NotFound("No student " + id));
    }

    // ---------- 1. register ----------

    /**
     * Registers a new student in a program.
     *
     * @param email     null to generate {@code first.last@student.example} (with 2, 3, ... on a clash)
     * @param startYear null for the current academic year
     */
    public StudentRecord register(String firstName, String lastName, String email, String programId, Integer startYear) {
        String first = requireName("firstName", firstName);
        String last = requireName("lastName", lastName);
        int year = startYear != null ? startYear : academicYear();
        int maxYear = LocalDate.now(clock).getYear() + 1;
        if (year < MIN_START_YEAR || year > maxYear) {
            throw new ApplicationException.Invalid("VALIDATION_ERROR",
                    "startYear must be between " + MIN_START_YEAR + " and " + maxYear);
        }
        Program program = programs.findById(programId)
                .orElseThrow(() -> new ApplicationException.NotFound("No program " + programId));
        String mail = email != null ? checkedEmail(email, null) : generatedEmail(first, last);

        StudentRecord student = insertWithNewIds(first, last, mail, year, new Membership(program.id(), program.name(), year, "active"));
        CrossStore.graphStep("registerStudent",
                () -> graph.createStudent(student.id(), student.fullName(), program.id(), year),
                () -> students.delete(student.id()));
        return student;
    }

    /**
     * Takes the next id and matriculation number and inserts. The unique indexes are the final guard: on a
     * duplicate (e.g. a number the seed already used) it takes the next number and tries again.
     */
    private StudentRecord insertWithNewIds(String first, String last, String email, int year, Membership program) {
        seedCounterOnce();
        DuplicateKeyException lastError = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String id = "student:" + sequences.next(STUDENT_COUNTER);
            String matriculation = matriculationNumber(year, sequences.next("matr-" + year));
            StudentRecord s = new StudentRecord(id, first, last, email, matriculation, year, program, List.of());
            try {
                students.insert(s);
                return s;
            } catch (DuplicateKeyException e) {
                lastError = e;
            }
        }
        throw new ApplicationException.Conflict("ID_EXHAUSTED", "Could not find a free id / matriculation number: "
                + (lastError != null ? lastError.getMessage() : ""));
    }

    /** The first time per run, move the counter past the highest seeded {@code student:<n>}. */
    private void seedCounterOnce() {
        if (counterSeeded.compareAndSet(false, true)) {
            sequences.raiseTo(STUDENT_COUNTER, students.maxStudentNumber());
        }
    }

    /**
     * {@code YY-0NN-NNN}: the seed generator uses {@code YY-9NN-NNN}, so admin-made numbers never collide with it.
     */
    static String matriculationNumber(int year, long n) {
        return "%02d-%03d-%03d".formatted(year % 100, (n / 1000) % 1000, n % 1000);
    }

    /** Academic years start in September: in December 2026 it is 2026, in March 2027 still 2026. */
    int academicYear() {
        LocalDate today = LocalDate.now(clock);
        return today.getMonthValue() >= Month.SEPTEMBER.getValue() ? today.getYear() : today.getYear() - 1;
    }

    private String generatedEmail(String first, String last) {
        String base = slug(first) + "." + slug(last);
        for (int i = 1; i <= 100; i++) {
            String candidate = base + (i == 1 ? "" : String.valueOf(i)) + EMAIL_DOMAIN;
            if (!students.emailTaken(candidate, null)) {
                return candidate;
            }
        }
        throw new ApplicationException.Conflict("EMAIL_TAKEN", "No free email for " + base);
    }

    /** "José María" -> "josemaria": accents dropped, only a-z and 0-9 kept. */
    static String slug(String name) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String s = plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return s.isEmpty() ? "student" : s;
    }

    private String checkedEmail(String email, String exceptId) {
        String mail = email.strip().toLowerCase(Locale.ROOT);
        if (!EMAIL.matcher(mail).matches()) {
            throw new ApplicationException.Invalid("VALIDATION_ERROR", "email: not a valid address");
        }
        if (students.emailTaken(mail, exceptId)) {
            throw new ApplicationException.Conflict("EMAIL_TAKEN", "Another student already uses " + mail);
        }
        return mail;
    }

    // ---------- 2. update (PUT / PATCH) ----------

    /**
     * PUT: replaces the profile (first name, last name, email). {@code id}, {@code matriculationNumber} and
     * {@code startYear} may be sent but must equal the stored values. Program and courses have their own endpoints.
     */
    public StudentRecord replace(String id, Map<String, Object> body) {
        for (String f : EDITABLE) {
            if (!(body.get(f) instanceof String)) {
                throw new ApplicationException.Invalid("VALIDATION_ERROR", f + ": required (PUT replaces the whole profile)");
            }
        }
        return change(id, body);
    }

    /**
     * PATCH (JSON Merge Patch, RFC 7396): only the fields sent change. All profile fields are required, so
     * {@code null} (which would clear a field) is refused.
     */
    public StudentRecord patch(String id, Map<String, Object> patch) {
        return change(id, patch);
    }

    private StudentRecord change(String id, Map<String, Object> body) {
        StudentRecord old = get(id);
        checkFields(old, body);
        String first = body.containsKey("firstName") ? requireName("firstName", body.get("firstName")) : old.firstName();
        String last = body.containsKey("lastName") ? requireName("lastName", body.get("lastName")) : old.lastName();
        String email = old.email();
        if (body.containsKey("email")) {
            if (!(body.get("email") instanceof String s)) {
                throw new ApplicationException.Invalid("VALIDATION_ERROR", "email: must be a string");
            }
            email = s.strip().equalsIgnoreCase(old.email()) ? old.email() : checkedEmail(s, id);
        }

        if (!students.updateProfile(id, first, last, email)) {
            throw new ApplicationException.NotFound("No student " + id); // deleted in the meantime
        }
        StudentRecord updated = new StudentRecord(id, first, last, email, old.matriculationNumber(), old.startYear(),
                old.program(), old.courses());
        if (!updated.fullName().equals(old.fullName())) {
            CrossStore.graphStep("updateStudent",
                    () -> graph.renameStudent(id, updated.fullName()),
                    () -> students.updateProfile(id, old.firstName(), old.lastName(), old.email()));
        }
        return updated;
    }

    /** Unknown fields and changed immutable fields are a 400, so a typo never passes silently. */
    private static void checkFields(StudentRecord old, Map<String, Object> body) {
        for (Map.Entry<String, Object> e : body.entrySet()) {
            String f = e.getKey();
            if (EDITABLE.contains(f)) {
                continue;
            }
            if (!IMMUTABLE.contains(f)) {
                throw new ApplicationException.Invalid("VALIDATION_ERROR",
                        f + ": unknown field; a student update can change " + EDITABLE);
            }
            Object stored = switch (f) {
                case "id" -> old.id();
                case "matriculationNumber" -> old.matriculationNumber();
                default -> old.startYear();
            };
            Object sent = e.getValue() instanceof Number n ? (Object) n.intValue() : e.getValue();
            if (!Objects.equals(String.valueOf(stored), String.valueOf(sent))) {
                throw new ApplicationException.Invalid("IMMUTABLE_FIELD", f + " cannot be changed");
            }
        }
    }

    // ---------- 3. delete ----------

    /**
     * Deletes the student from both stores. MongoDB goes first because its undo is cheap (insert the document we
     * got back); rebuilding dozens of TOOK edges in Neo4j would not be.
     */
    public void delete(String id) {
        Map<String, Object> deleted = students.delete(id)
                .orElseThrow(() -> new ApplicationException.NotFound("No student " + id));
        CrossStore.graphStep("deleteStudent",
                () -> {
                    graph.deleteStudent(id);
                    return true;
                },
                () -> students.restore(deleted));
    }

    private static String requireName(String field, Object value) {
        if (!(value instanceof String s) || s.isBlank()) {
            throw new ApplicationException.Invalid("VALIDATION_ERROR", field + ": must not be blank");
        }
        if (s.strip().length() > 100) {
            throw new ApplicationException.Invalid("VALIDATION_ERROR", field + ": at most 100 characters");
        }
        return s.strip();
    }
}
