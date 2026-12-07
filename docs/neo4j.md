# Neo4j structure

Neo4j holds the **relationships** of the USI Faculty of Informatics domain. Nodes are kept thin (only `id` and `name`); all descriptive details live in MongoDB under the same ids. Relationships carry the properties that graph queries filter on.

Sources of truth:

- Constraints and indexes: `DataBase-infrastructure/neo4j/init/01-constraints.cypher`
- Seed load: `DataPipeline/loaders/neo4j_loader.py` (UNWIND + MERGE on `id`, safe to re-run)
- Runtime writes (admin API): `BackEnd/dal/src/main/java/ch/usi/studysystem/dal/neo4j/Neo4jStudentGraphWriter.java`

## Graph model

```mermaid
graph LR
    Student -- "ENROLLED_IN<br/>startYear, status" --> Program
    Program -- "INCLUDES<br/>type, studyYear" --> Course
    Professor -- "TEACHES<br/>role" --> Course
    Student -- "TOOK<br/>semester, status, grade" --> Course
    Course -- "REQUIRES<br/>source" --> Course
```

## Node labels

All four labels have the same two properties.

| Label | `id` format | `name` comes from | Example |
|---|---|---|---|
| `Program` | `program:<n>` | program name, without degree prefix | `{id: "program:30", name: "Informatics"}` |
| `Course` | `course:<search.usi.ch id>` | course title | `{id: "course:35278136", name: "Theory of Computation"}` |
| `Professor` | `prof:<32-hex hash>` | `"<firstName> <lastName>"` | `{id: "prof:010c4943...", name: "Nicola Gnecco"}` |
| `Student` | `student:<n>` | `"<firstName> <lastName>"` | `{id: "student:1", name: "Engelbert Figueroa"}` |

| Property | Type | Notes |
|---|---|---|
| `id` | String | Unique per label. Same value as `_id` in the matching MongoDB collection. |
| `name` | String | Display name only, for graph results and the Graph page. |

Programs in the dataset: Informatics (bachelor, `program:30`), Informatics (master, `program:22`), Artificial Intelligence (`program:54`), Data Science (`program:105`), Software Engineering with AI (`program:106`). The bachelor/master level is stored in MongoDB only.

## Relationship types

| Type | Direction | Properties | Meaning |
|---|---|---|---|
| `INCLUDES` | `(:Program)-[:INCLUDES]->(:Course)` | `type`: `"compulsory"` or `"elective"`; `studyYear`: Integer 1..6 | The program's curriculum lists the course. |
| `TEACHES` | `(:Professor)-[:TEACHES]->(:Course)` | `role`: `"director"` or `"assistant"` | Teaching staff of the course. |
| `REQUIRES` | `(:Course)-[:REQUIRES]->(:Course)` | `source`: `"scraped"` or `"synthetic"` | The start course requires the end course as a prerequisite. Always acyclic (the loader drops edges that would close a cycle). |
| `ENROLLED_IN` | `(:Student)-[:ENROLLED_IN]->(:Program)` | `startYear`: Integer; `status`: `"active"` or `"graduated"` | The student's program. One per student. |
| `TOOK` | `(:Student)-[:TOOK]->(:Course)` | `semester`: String like `"2024-fall"`; `status`: `"enrolled"`, `"passed"` or `"failed"`; `grade`: Float 1..6 or null | One edge per student and course (no retakes). `grade` is null while `status` is `"enrolled"`. |

Notes on `REQUIRES`: scraped prerequisites (from course pages, matched by title) win. Synthetic ones are only kept for courses that have no scraped prerequisite.

## Constraints and indexes

| Name | Kind | Target |
|---|---|---|
| `program_id` | Uniqueness constraint (also an index) | `(:Program).id` |
| `course_id` | Uniqueness constraint | `(:Course).id` |
| `professor_id` | Uniqueness constraint | `(:Professor).id` |
| `student_id` | Uniqueness constraint | `(:Student).id` |
| `course_name` | Range index | `(:Course).name` |
| `professor_name` | Range index | `(:Professor).name` |
| `took_status` | Relationship index | `[:TOOK].status` |
| `includes_type` | Relationship index | `[:INCLUDES].type` |

## Seed data volume

From `DataPipeline/data/canonical/*.jsonl`:

| Item | Count |
|---|---|
| Program nodes | 5 |
| Course nodes | 135 |
| Professor nodes | 173 |
| Student nodes | 600 |
| `INCLUDES` | 151 |
| `TEACHES` | 369 (216 director, 153 assistant) |
| `ENROLLED_IN` | 600 (307 active, 293 graduated) |
| `TOOK` | 8143 (5983 passed, 1960 enrolled, 200 failed) |
| `REQUIRES` | up to 50 before matching (23 scraped entries, 27 synthetic); the exact number depends on title matching and cycle removal |

## Runtime writes (admin API)

The read-only UI never writes. The admin write API keeps Neo4j in sync with MongoDB (MongoDB first, Neo4j second, with compensation on failure):

```cypher
// Register student
MATCH (p:Program {id: $programId})
MERGE (s:Student {id: $id}) SET s.name = $name
MERGE (s)-[e:ENROLLED_IN]->(p) SET e.startYear = $startYear, e.status = 'active'

// Enrol in a course (one TOOK per pair)
MATCH (s:Student {id: $studentId}), (c:Course {id: $courseId})
MERGE (s)-[t:TOOK]->(c)
SET t.semester = $semester, t.status = 'enrolled', t.grade = null

// Set grade
MATCH (:Student {id: $studentId})-[t:TOOK]->(:Course {id: $courseId})
SET t.status = $status, t.grade = $grade

// Delete student
MATCH (s:Student {id: $id}) DETACH DELETE s
```

Before enrolling, the API checks in the graph that the course is in the student's program (`ENROLLED_IN` then `INCLUDES`) and that every `REQUIRES` target has a `TOOK {status: 'passed'}` edge.

## Example query

```cypher
// Courses a student can take next: in their program, not taken yet, all prerequisites passed
MATCH (s:Student {id: 'student:2'})-[:ENROLLED_IN]->(:Program)-[i:INCLUDES]->(c:Course)
WHERE NOT (s)-[:TOOK]->(c)
  AND ALL(pre IN [(c)-[:REQUIRES]->(p) | p] WHERE (s)-[:TOOK {status: 'passed'}]->(pre))
RETURN c.id, c.name, i.type, i.studyYear
ORDER BY i.studyYear, c.name
```
