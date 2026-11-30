# PHASE-5: feature development

PHASE-5 is the phase of active feature development. The foundation is in place: a shared UI kit, the
Professors reference page, a paged and sortable API, and CI. Each team member now builds features on top of it:
new pages, endpoints and queries for **Neo4j**, **MongoDB** and **Elasticsearch**. PHASE-5 collects the
finished features and is merged into `main` at the end of the phase.

## Workflow

1. **Start from the latest PHASE-5**
   ```bash
   git checkout PHASE-5 && git pull
   git checkout -b feature/<short-name>
   ```
2. **Implement the feature.** Use the Professors page and [`ADDING-A-FEATURE.md`](ADDING-A-FEATURE.md) as the reference.
3. **Bring in the latest PHASE-5 and resolve conflicts** before opening the PR:
   ```bash
   git fetch origin && git merge origin/PHASE-5
   ```
4. **Push your branch and open a PR into `PHASE-5`** (not `main`).
5. **Wait for CI** (`Backend tests`, `Frontend build`) to pass and **ask another developer for an approval**.
6. **Merge with "Squash and merge"**, so each feature lands as a single commit.

> [!IMPORTANT]
> Nobody pushes to `PHASE-5` directly. Every change goes through a PR with at least one approval, and PRs are squash-merged.

## What changed since the proposal

| Topic | Proposal | Now |
|---|---|---|
| Elasticsearch | Search over USI data (`usi-courses`) **and** query logs | **Query logs only**, with Kibana as the UI (agreed with the professor). The 7 graded ES queries run over `query-logs` / `query-spans`. Indexing USI data is an optional extra |
| Domain | USI courses, professors, programs | **Faculty of Informatics only**, one academic year, no University/Faculty entities. Lean model: programs, courses, professors, students |
| Neo4j / Mongo split | Open | Neo4j holds relationships, and its nodes carry only `id` + `name`. MongoDB holds the full records |
| Backend | Python / Java / C# to be decided | **Java 21, Spring Boot**, Maven multi-module (`api` / `application` / `domain` / `dal` / `infrastructure`) |
| Study planner | Neo4j → Mongo → Elastic "similar courses" | Neo4j → Mongo. There is no Elastic step, because ES no longer stores courses |
| Frontend | React, vibe-coded | React + Vite + Tailwind with our own UI kit (light theme, azure accent) and a query inspector on every page |

## Feature scope

Each feature is one PR: a backend endpoint, a frontend page and the queries behind it. **Done** means it works
on the real DBs, its queries show up in the query inspector and in `query-logs`, and it is documented in Scalar.

### Level 1: graded queries (1.5 pt, do first)

| # | Feature | DB | Notes |
|---|---|---|---|
| 1 | **7 Neo4j queries** | Neo4j | Pattern match, variable-length prerequisites, shortest path, aggregation, negation, eligibility, shared neighbours ([requirements](DataBase-infrastructure/neo4j/REQUIREMENTS.md)) |
| 2 | **7 MongoDB queries** | MongoDB | Filter + projection, `$elemMatch`, `$group`, `$lookup`, `$bucket`, `$text`, update ([requirements](DataBase-infrastructure/mongo/REQUIREMENTS.md)) |
| 3 | **7 Elasticsearch queries** | Elasticsearch | Over the query logs: full-text over raw queries, bool + range, percentiles per DB, date histogram, nested, flattened params, top hits / significant terms ([requirements](DataBase-infrastructure/elastic/REQUIREMENTS.md)) |
| 4 | **Queries page** | all | All 21 queries in one page, each runnable with one click, with the raw query and result |
| 5 | **Traffic replay generator** | Elasticsearch | Calls the API in a loop to fill the logs (target: 50k spans over 30 simulated days), tagged `replay-bot` |

> [!IMPORTANT]
> Freeze Level 1 before polishing the app.

### Level 2: the application (1 pt)

| # | Feature | DB | Notes |
|---|---|---|---|
| 6 | **Professors** | MongoDB | **Done.** This is the reference page: search, sort, paging, details modal |
| 7 | **Courses catalog** | MongoDB + Neo4j | List, search and sort. The details modal shows professors, programs and the full prerequisite chain (Neo4j) |
| 8 | **Programs** | MongoDB + Neo4j | List of programs. Curriculum by study year, compulsory vs. elective |
| 9 | **Students** | MongoDB | List with search. Details show the program, courses taken, grades and ECTS progress |
| 10 | **Study planner** | Neo4j → MongoDB | Pick a student, get the courses whose prerequisites they have passed (Neo4j), shown with their details (Mongo). This is the main integration feature |
| 11 | **Graph view** | Neo4j | Draws a Neo4j result: a course's prerequisite tree, or how two professors are connected |
| 12 | **Logs page** | Elasticsearch | Table over `query-logs` (filter by route, DB, status) and a link to Kibana. The inspector links each call to its trace |
| 13 | **Admin write endpoint** | MongoDB → Neo4j | API only, behind the admin login: e.g. record a grade, written to Mongo and then Neo4j in one service call |

### Level 3: Spark (0.5 pt)

| # | Feature | Notes |
|---|---|---|
| 14 | **Spark use cases** | Load the canonical JSON, write and reload Parquet, re-run 4–6 queries with DataFrames. Bonus: one query as both RDD and DataFrame, and a JSON vs. Parquet timing comparison |

### Optional

- Indexing courses and professors in Elasticsearch for fuzzy search and "similar courses" (section 8 of the [ES requirements](DataBase-infrastructure/elastic/REQUIREMENTS.md)).
- Deployment to free cloud tiers.
