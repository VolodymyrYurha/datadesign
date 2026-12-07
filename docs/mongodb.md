# MongoDB structure

MongoDB (database `usi`) holds the **full records** of the domain. There is one collection per entity. Relationships are embedded on both sides as small summaries (extended reference pattern: the other side's id plus its display name and the relationship properties), so a details page needs a single read. The ids are the same as the `id` property of the matching Neo4j nodes.

Sources of truth:

- Collections, `$jsonSchema` validators, indexes: `DataBase-infrastructure/mongo/init/01-collections.js` (validation level `strict`, action `error`)
- Seed load: `DataPipeline/loaders/mongo_loader.py` (`replaceOne` upsert by `_id`, safe to re-run; `null` fields are omitted)
- Runtime writes (admin API): `BackEnd/dal/src/main/java/ch/usi/studysystem/dal/mongo/MongoStudentWriteRepository.java`, `MongoSequenceGenerator.java`

## Collections overview

```mermaid
erDiagram
    programs ||--o{ courses : "courses[] / programs[]"
    professors }o--o{ courses : "courses[] / professors[]"
    courses }o--o{ courses : "prerequisites[]"
    students }o--|| programs : "program"
    students }o--o{ courses : "courses[]"
```

| Collection | `_id` format | Documents (seed) | Embedded references |
|---|---|---|---|
| `programs` | `program:<n>` | 5 | `courses[]` |
| `courses` | `course:<search.usi.ch id>` | 135 | `professors[]`, `programs[]`, `prerequisites[]` |
| `professors` | `prof:<32-hex hash>` | 173 | `courses[]` |
| `students` | `student:<n>` | 600 | `program`, `courses[]` (with grades) |
| `counters` | counter name | created on demand | none |

The `counters` collection has no validator and is created by the backend the first time a student is registered.

## programs

| Field | Type | Required | Notes |
|---|---|---|---|
| `_id` | string | yes | |
| `name` | string | yes | Without degree prefix, e.g. `"Informatics"` |
| `level` | `"bachelor"` or `"master"` | yes | |
| `ects` | int | | 180 for bachelor, 120 for master |
| `durationSemesters` | int | | |
| `language` | string or null | | |
| `description` | string or null | | |
| `courses[]` | array | | `{ courseId, title, type: "compulsory"/"elective", studyYear: 1..6 }` |

```json
{
  "_id": "program:30",
  "name": "Informatics",
  "level": "bachelor",
  "ects": 180,
  "durationSemesters": 6,
  "language": "en",
  "description": "The Bachelor in Informatics consists of an innovative, proje...",
  "courses": [
    { "courseId": "course:35278135", "title": "Numerical Computing", "type": "elective", "studyYear": 3 },
    { "courseId": "course:35278136", "title": "Theory of Computation", "type": "elective", "studyYear": 3 }
  ]
}
```

## courses

| Field | Type | Required | Notes |
|---|---|---|---|
| `_id` | string | yes | |
| `title` | string | yes | |
| `semester` | `"fall"` or `"spring"` | yes | |
| `ects` | double/int > 0 | | Missing when the source page shows none (6 courses) |
| `language`, `description`, `objectives`, `examInfo`, `url` | string or null | | Scraped from search.usi.ch |
| `professors[]` | array | | `{ professorId, name, role: "director"/"assistant" }` |
| `programs[]` | array | | `{ programId, name, type: "compulsory"/"elective", studyYear: 1..6 }` |
| `prerequisites[]` | array | | `{ courseId, title, source: "scraped"/"synthetic" }` (this course requires those) |

```json
{
  "_id": "course:35278136",
  "title": "Theory of Computation",
  "semester": "spring",
  "ects": 6.0,
  "language": "en",
  "description": "The course explores what can and cannot be solved on a compu...",
  "objectives": "The class introduces the fundamental mathematical properties...",
  "examInfo": "There will be a written final exam covering both theory and ...",
  "url": "https://search.usi.ch/en/courses/35278136/theory-of-computation",
  "professors": [
    { "professorId": "prof:f913bd4bbb53ce5a5e46f7a86cf838c9", "name": "Natasha Sharygina", "role": "director" },
    { "professorId": "prof:c5986968ad24d64f08ec78ec087b31ba", "name": "Laura Pozzi", "role": "director" }
  ],
  "programs": [
    { "programId": "program:30", "name": "Informatics", "type": "elective", "studyYear": 3 }
  ],
  "prerequisites": [
    { "courseId": "course:35278154", "title": "Automata & Formal Languages", "source": "scraped" }
  ]
}
```

## professors

Everyone who teaches a course (directors and assistants).

| Field | Type | Required | Notes |
|---|---|---|---|
| `_id` | string | yes | |
| `firstName` | string | yes | |
| `lastName` | string | yes | |
| `position` | string or null | | e.g. `"Assistant Professor"`, `"Lecturer"` |
| `profileUrl` | string or null | | search.usi.ch profile |
| `courses[]` | array | | `{ courseId, title, role: "director"/"assistant" }` |

```json
{
  "_id": "prof:010c494327bb9089788f82ac4f89512b",
  "firstName": "Nicola",
  "lastName": "Gnecco",
  "position": "Assistant Professor",
  "profileUrl": "https://search.usi.ch/en/people/010c494327bb9089788f82ac4f89512b/gnecco-nicola",
  "courses": [
    { "courseId": "course:35278155", "title": "Bachelor Project", "role": "director" }
  ]
}
```

## students

Generated data. Each student embeds their program and their full course history with grades.

| Field | Type | Required | Notes |
|---|---|---|---|
| `_id` | string | yes | |
| `firstName`, `lastName` | string | yes | |
| `email` | string | yes | `first.last@student.example` |
| `matriculationNumber` | string | yes | `YY-NNN-NNN`, unique index |
| `startYear` | int | yes | Immutable after creation |
| `program` | object | | `{ programId, name, startYear, status: "active"/"graduated" }` |
| `courses[]` | array | | `{ courseId, title, ects, semester, status, grade }` |
| `courses[].semester` | string | | e.g. `"2025-fall"` |
| `courses[].status` | `"enrolled"`, `"passed"` or `"failed"` | | |
| `courses[].grade` | double/int 1..6 or null | | Absent while enrolled |

One entry per student and course (no retakes).

```json
{
  "_id": "student:2",
  "firstName": "Jeffrey",
  "lastName": "Dobes",
  "email": "jeffrey.dobes@student.example",
  "matriculationNumber": "25-996-912",
  "startYear": 2025,
  "program": { "programId": "program:54", "name": "Artificial Intelligence", "startYear": 2025, "status": "active" },
  "courses": [
    { "courseId": "course:35278206", "title": "Business Plans and Business Models", "ects": 3.0,
      "semester": "2025-fall", "status": "passed", "grade": 4.75 },
    { "courseId": "course:35278345", "title": "Programming Styles", "ects": 3.0,
      "semester": "2025-fall", "status": "passed", "grade": 5.0 }
  ]
}
```

## counters

Atomic sequences for new student ids and matriculation numbers (`findOneAndUpdate` with `$inc` and `upsert`, the MongoDB equivalent of a SQL `IDENTITY`).

| `_id` | Used for |
|---|---|
| `"student"` | Next `student:<n>` id |
| `"matr-<year>"` | Next matriculation number for that start year |

```json
{ "_id": "student", "seq": 601 }
```

## Indexes

Besides the default `_id` index on every collection:

| Collection | Keys | Options |
|---|---|---|
| `courses` | `{ semester: 1 }` | |
| `courses` | `{ "professors.professorId": 1 }` | multikey |
| `courses` | `{ "programs.programId": 1 }` | multikey |
| `courses` | `{ title: "text", description: "text", objectives: "text" }` | name `course_text` |
| `professors` | `{ lastName: 1 }` | |
| `students` | `{ "program.programId": 1 }` | |
| `students` | `{ "courses.courseId": 1 }` | multikey |
| `students` | `{ matriculationNumber: 1 }` | unique |

## Consistency between collections

Because summaries are duplicated (a course title appears in `programs.courses[]`, `professors.courses[]` and `students.courses[]`), the seed loader builds every side from the same dataset. At runtime only students are written (admin API): a student write touches the `students` document and the Neo4j graph together, with compensation if the second store fails. Programs, courses and professors are read-only after the seed load.
