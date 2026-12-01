# Adding a feature: the professors example

The Professors page is a small, complete example of one read feature going through every layer.
Copy its shape for new features. The request flows like this:

```
FrontEnd  ProfessorsPage.tsx ──GET /api/professors?q=lan──┐
                                                          v
api           ProfessorController      (controller)        ── returns ApiResponse<List<Professor>>
application   ProfessorService         (use case)          ── knows only the interface below
domain        ProfessorRepository      (interface) + Professor (model)
dal/mongo     MongoProfessorRepository (implementation)    ── writes the query as JSON
domain/db     MongoService             (interface)         ── the generic "run this Mongo query"
dal/mongo     MongoDatabaseService     (driver code)       ── extends DatabaseService: times + logs every query
                                                          │
          QueryListeners ──> log line, response meta.queries (inspector), Elasticsearch query-spans
```

## The layers, with their .NET equivalents

| File | Layer | .NET equivalent | What it does |
|---|---|---|---|
| `domain/.../professor/Professor.java` | Domain model | A `record` in `Core/Domain` | Plain data. A Java `record` is like a C# `record`: immutable, with equals and getters (`p.lastName()`) |
| `domain/.../professor/ProfessorRepository.java` | Domain interface | `IProfessorRepository` | What the app needs, not how it is stored |
| `dal/.../mongo/MongoProfessorRepository.java` | DAL | `ProfessorRepository : IProfessorRepository` in the Infrastructure project | Builds the Mongo query as JSON, sends it through `MongoService`, maps the `Map` result to `Professor` |
| `application/.../professor/ProfessorService.java` | Application | `ProfessorService` in the Application/BLL project | Use cases and rules (here: trim and cap the search text) |
| `api/.../controllers/ProfessorController.java` | API | `[ApiController] ProfessorsController` | HTTP mapping, 404 for a missing id, OpenAPI docs |
| `FrontEnd/src/pages/ProfessorsPage.tsx` | UI | A Razor page / view | Loads data with `useApi`, renders `DataTable` + `DetailsPanel` from the UI kit |

## How the pieces are wired (dependency injection)

- `@Service`, `@Repository`, `@RestController` are like registering a class in `builder.Services`.
  Spring scans the packages and registers them as singletons, like `AddSingleton<IProfessorRepository, MongoProfessorRepository>()`.
- Constructor parameters are injected by type, exactly like ASP.NET Core constructor injection.
  `ProfessorService(ProfessorRepository professors)` gets `MongoProfessorRepository` because it is the only
  implementation of that interface.
- Maven modules enforce the direction: `application` cannot even see `dal`, so it can only use the interface.

## Why the repository goes through MongoService

`MongoProfessorRepository` never touches the Mongo driver. It writes the query as mongosh-style JSON
(the same thing you would type in DbGate or mongosh) and calls `mongo.aggregate(...)` / `mongo.find(...)`.
`MongoDatabaseService` runs it inside `DatabaseService.execute`, which gives every feature for free:

- the query, its params, time and row count in the frontend query inspector (right-hand panel),
- one log line (`db.mongodb : aggregate 3 ms, rows=9 | ...`),
- a document in the `query-spans` Elasticsearch data stream (Kibana).

User input is put into the JSON with `quote(...)` (a JSON string literal) and `Pattern.quote(...)` for regexes,
never pasted raw, so a search text cannot change the query.

## Frontend: theme and UI kit

The look comes from one place, so new pages match without extra CSS:

- `FrontEnd/src/index.css`: design tokens (azure `brand-*` scale, `canvas`/`surface`/`line`/`muted`, one color per DB).
  Tailwind turns them into classes like `bg-brand-600` or `text-muted`. Think of it as a shared `ResourceDictionary`.
- `FrontEnd/src/ui/`: shared components. `Button`, `SearchInput`/`Input`, `Badge`/`DbBadge`, `Tabs`, `Card`/`StatCard`,
  `DataTable`, `DetailsPanel`/`Section`, `Modal`, `Alert`/`EmptyState`, `PageHeader`. Import them from `'../ui'`.
- `FrontEnd/src/hooks/useApi.ts`: `useApi(path)` loads data (pass `null` to skip) and `useDebounced(value)` for search boxes.
  Every call goes through `apiGet`, so the query inspector shows the raw query, the DB and the timing automatically.
- The **UI kit** page in the app (sidebar, System group) shows every component with sample data.
  The same components are on the "Design system" page in Figma.

A new list page is: `PageHeader` with a `DbBadge`, a `SearchInput`, a full-width `DataTable` with a `columns` array and a
`Pagination` footer, and a `Modal` with the details of the clicked row. Copy `ProfessorsPage.tsx`.

## Paging

List endpoints return one page, not everything:

- `domain/common/PageRequest` (page is 1-based, defaults page 1 / size 20, max 100, `size=0` = all rows, bad values are clamped) and
  `domain/common/Page<T>` (`items`, `page`, `size`, `total`, `totalPages`). Same idea as a `PagedResult<T>` in .NET.
- Controller: `@RequestParam(defaultValue = ...) int page, int size` -> `new PageRequest(page, size)`.
- Mongo: one `aggregate` with `$match`, `$sort`, then `$facet` with `items: [$skip, $limit]` and `total: [$count]`,
  so the page and the total come back in one query (see `MongoProfessorRepository.search`).
  For Neo4j use `SKIP $offset LIMIT $size` plus a `count(*)` query.
- Frontend: `Page<T>` in `api/types.ts`, `<Pagination />` in the `DataTable` footer. The rows-per-page choice
  (10/20/50/100/All, default 20) is remembered per page with `usePersistentState`.

## Sorting

- `domain/common/SortRequest` from `?sort=name&order=asc|desc`. The repository allow-lists the fields it knows and
  maps them to real columns (unknown fields fall back to the default), so user input never lands in a query.
- Mongo: `$addFields` computes lower-cased sort keys (and counts such as `_courseCount`), then `$sort` on them
  with `_id` as the last tie-breaker so pages never overlap (see `MongoProfessorRepository.sortStage`).
- Frontend: give a `Column` a `sortKey` and pass `sort` / `onSortChange` to `DataTable`; the header becomes a toggle.
  Sorting is server-side, so it is correct across pages.

## Routing: list, modal and full page

The URL is the state (`FrontEnd/src/router.tsx`, a tiny router with no dependency, like Blazor routing):

- `/courses` is the list. Clicking a row adds `?open=35265626`, which opens the details modal, so Back closes it.
- The modal's "Open as page" button (expand icon) goes to `/courses/35265626`, the same content as a page.
- Links inside the details (a professor, a prerequisite) go to that entity's page, so you can walk
  professor -> course -> prerequisite -> back with the browser buttons.
- In URLs the id prefix is dropped (`course:35265626` -> `/courses/35265626`); `routes.ts` converts both ways.
- A page registers its full-page view as `detail` in `pages` in `App.tsx`.

## A Neo4j repository: the courses example

`dal/neo4j/Neo4jCourseGraphRepository` is the template for Cypher queries:

- The query is a constant string; every value is a `$parameter` (`Map.of("id", courseId)`), never concatenated.
  Like `SqlParameter` instead of string building.
- It goes through `Neo4jService.query(...)`, so it gets the same timing, logging and inspector entry as Mongo.
- Results come back as `Map`s keyed by the `RETURN` aliases; map them to a domain record.

`application/course/CourseService.details` shows the polyglot part: one request reads the record from MongoDB and the
prerequisite graph from Neo4j, and the inspector shows all four queries under that one request.

## Tests

- `MongoProfessorRepositoryTest`: `MongoService` mocked with Mockito (like Moq): checks the mapping and that
  user input is escaped. No database needed.
- `SystemHealthServiceTest` shows the same pattern for an application service.

## Checklist for the next feature

1. Model + repository interface in `domain/<feature>/`.
2. Implementation in `dal/<store>/`, using `Neo4jService` / `MongoService` / `ElasticService`.
3. Service in `application/<feature>/` (inject the interface).
4. Controller in `api/controllers/` returning `ApiResponse.ok(...)`; throw `NotFoundException` for 404.
5. Types in `FrontEnd/src/api/types.ts`, a page in `FrontEnd/src/pages/` built from `src/ui` components, an entry in `pages` in `App.tsx`.
6. A unit test with the DB service mocked.
7. Rebuild: `docker compose up -d --build api web` (in `DataBase-infrastructure/`).
