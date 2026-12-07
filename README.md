# USIverse

Course project for Data Design and Modeling (USI, Prof. Brambilla). A study system over USI academic
data that keeps different data in different NoSQL stores and combines them in one app.

## How to run locally

The whole stack (3 databases, their UIs, Spark, API and frontend) runs in Docker. The databases come up already filled with the real scraped dataset.

### 1. Prerequisites

- Docker Desktop with at least 6 GB of RAM assigned (Settings > Resources)
- Git
- Only to develop from the IDE (optional): JDK 21 (`brew install openjdk@21`) and Node 20+

### 2. Configure

```bash
git clone https://github.com/VolodymyrYurha/datadesign.git
cd datadesign/DataBase-infrastructure
cp .env.example .env
```

The defaults in `.env` work as they are: Neo4j password `usi-study-pass`, admin login `admin` / `admin`, 1 GB heap each for Neo4j and Elasticsearch. Change them in `.env` if you want.

### 3. Start

```bash
docker compose up -d --build
```

The first run takes a few minutes (image downloads and the Maven and npm builds). The one-shot services run in this order and then exit:

1. `mongo-init` creates the MongoDB collections, `$jsonSchema` validators and indexes
2. `seed` loads `DataPipeline/data/canonical` into Neo4j (constraints first) and MongoDB: 913 nodes / 9,300 relationships in Neo4j; 5 programs, 135 courses, 173 professors, 600 students in MongoDB
3. `elastic-init` creates the ILM policy, index templates and the `query-logs` / `query-spans` data streams
4. `kibana-init` imports the Kibana data views and saved searches

`api` starts only after these finish. Check progress with `docker compose ps -a` and `docker compose logs -f seed api`.

### 4. Open

| URL | What | Login |
|---|---|---|
| http://localhost:5173 | Frontend (query inspector on every page) | none (read-only) |
| http://localhost:8080/scalar | API docs (Scalar) | admin endpoints: `admin` / `admin` via `POST /api/auth/token` |
| http://localhost:8080/api/system/health | Pings all three DBs (200 if all up, 503 otherwise) | none |
| http://localhost:7474 | Neo4j Browser (connect to `bolt://localhost:7687`) | `neo4j` / `usi-study-pass` |
| http://localhost:8081 | DbGate, MongoDB web UI (`USI MongoDB` connection preconfigured) | none |
| http://localhost:5601 | Kibana (query logs: Discover > `Query spans (per DB call)`) | none |
| http://localhost:4040 | Spark UI, only while a Spark run is in progress | none |

DB ports for drivers and desktop tools: Neo4j bolt `7687`, MongoDB `27017` (database `usi`, no auth), Elasticsearch `9200` (no auth).

The `spark` service runs the query-log analytics job at start and then every 15 minutes (`SPARK_INTERVAL_MINUTES`). Trigger a run now with `docker compose exec spark /opt/spark-job/run.sh once`. Details: [`DataPipeline/spark`](DataPipeline/spark/README.md).

### 5. Everyday commands

All from `DataBase-infrastructure/`:

```bash
docker compose up -d --build api        # rebuild one service after a code change (or web, seed, spark)
docker compose up -d --build seed       # reload the data after the dataset changes (upserts by id)
docker compose stop                     # stop, keep the data
docker compose down                     # remove the containers, keep the data volumes
docker compose down -v                  # remove everything incl. the DB volumes (next up re-seeds from scratch)
```

The database structures are documented in [`docs/`](docs/): [Neo4j](docs/neo4j.md), [MongoDB](docs/mongodb.md), [Elasticsearch](docs/elasticsearch.md).

## Project layout

| Folder | What | Stack |
|---|---|---|
| `DataBase-infrastructure/` | docker-compose for the whole stack + DB creation scripts | Neo4j 5.26, MongoDB 8.0, Elasticsearch 9.4, Kibana, DbGate |
| `BackEnd/` | REST API, one layer per DB + integration layer | Java 21, Spring Boot 4.2, Scalar API docs |
| `FrontEnd/` | Read-only UI with a query inspector | React 19, Vite, TypeScript, Tailwind |
| `DataPipeline/` | Scraping, data generation, loaders, Spark | Python 3, PySpark |

Current phase, team workflow and feature scope: [`PHASE-5.md`](PHASE-5.md).

## Develop from the IDE

Start only the databases (and their UIs if you want them), then run the backend and frontend locally:

```bash
cd DataBase-infrastructure
docker compose up -d seed elastic-init             # Neo4j + Mongo (filled) + Elasticsearch; + mongo-ui kibana kibana-init

cd ../BackEnd
./mvnw install -DskipTests                           # first time only
./mvnw spring-boot:run -pl api                       # http://localhost:8080

cd ../FrontEnd
npm install
npm run dev                                          # http://localhost:5173
```

If the `api` or `web` container is running, stop it first (`docker compose stop api web`), since it uses the same port.

## Backend layout

`BackEnd/` is a Maven multi-module build. The parent `pom.xml` is the equivalent of a .NET `.sln`,
and each module is a project:

| Module | .NET analogue | Contains |
|---|---|---|
| `api` | WebAPI (startup project) | `main()`, controllers, `ApiResponse` envelope, error handler, CORS/OpenAPI config, trace-id filter, `application.yml` |
| `application` | BLL / Application | Services and use cases. Uses only `domain` interfaces |
| `domain` | Core / Domain | Models and repository interfaces. Plain Java, no DB code |
| `dal` | DAL | Neo4j, MongoDB and Elasticsearch implementations of the `domain` interfaces |
| `infrastructure` | Infrastructure | Cross-cutting: query tracing, security (admin guard, later) |

References point inward: `api -> application, dal, infrastructure`, `dal -> domain, infrastructure`,
`application -> domain`, `infrastructure -> domain`. Maven fails the build if a module uses a class
from a module it doesn't reference.

Adding a feature usually means: a model + repository interface in `domain`, the implementation in
`dal/<store>`, a service in `application`, and a controller in `api`. The Professors page is a worked
example through every layer: [`ADDING-A-FEATURE.md`](ADDING-A-FEATURE.md). The DB health check
(`SystemHealthService` using `Neo4jService`/`MongoService`/`ElasticService` -> `SystemController`)
is a working example.

Run it with `./mvnw install -DskipTests && ./mvnw spring-boot:run -pl api` from `BackEnd/`, or open `BackEnd/pom.xml` in
IntelliJ and run `StudySystemApplication`.

### Database services and query logging

Raw DB access goes through one service per database. Each is an interface in `domain` (like an
`IXxxService` in .NET) with its implementation in `dal`, built on a shared abstract base class:

```
domain/db/Neo4jService     <- dal/neo4j/Neo4jDatabaseService    : query(cypher, params), write(cypher, params)
domain/db/MongoService     <- dal/mongo/MongoDatabaseService    : find, aggregate, count, runCommand (JSON, mongosh syntax)
domain/db/ElasticService   <- dal/elastic/ElasticDatabaseService: search, count, info (JSON, Kibana Dev Tools syntax)
                                     extends dal/common/DatabaseService (abstract)
```

- **Inject the interface**, never the implementation: `public CourseService(Neo4jService neo4j, MongoService mongo)`.
  In unit tests, pass `Mockito.mock(Neo4jService.class)` instead (see `SystemHealthServiceTest`).
- **`DatabaseService.execute(...)`** is the one place every query passes through. It times the call,
  counts rows, wraps checked driver exceptions in `DatabaseException`, and publishes a `QuerySpan`
  (db, raw query, params, ms, rows, error) to every `QueryListener`.
- **Query listeners** (`infrastructure/tracing`) are pluggable, like EF Core interceptors. To add one,
  implement `QueryListener` and annotate it with `@Component`. Current listeners:
  - `LoggingQueryListener`: one log line per query, with logger name `db.neo4j` / `db.mongodb` / `db.elasticsearch`,
    so you can tune them separately, e.g. `logging.level.db.neo4j: DEBUG`
  - `RequestTraceQueryListener`: adds the query to the HTTP response's `meta.queries` (frontend inspector)
- Results are plain `Map`/`List` values (ObjectIds and dates become strings, Neo4j nodes become maps with
  `elementId` and `labels`), so nothing outside `dal` depends on a DB driver.

Example log line (the trace id in brackets matches the `X-Trace-Id` response header):

```
[5fc515f4-…] db.neo4j : query 261 ms, rows=1 | CALL dbms.components() YIELD … | params={}
```

### Query inspector contract

Every response uses the same envelope:

```json
{
  "data": { },
  "meta": {
    "traceId": "…",
    "durationMs": 24,
    "queries": [
      { "db": "neo4j", "operation": "health", "query": "CALL dbms.components() …", "params": {}, "durationMs": 15, "rows": null, "error": null }
    ]
  },
  "error": null
}
```

Every query made through the database services above shows up in `meta.queries` and in the frontend
inspector automatically. Each request also gets an `X-Trace-Id` header.

Finished requests go to every `TraceSink`:

- `LoggingTraceSink`: one summary log line per request
- `ElasticQueryLogSink` (`dal/elastic`): one document per request in the `query-logs` data stream and one per
  DB call in `query-spans`, written in the background with `_bulk`, so a slow or stopped Elasticsearch never
  affects a response. The trace records time, route template, status, error, caller (`admin` / `anonymous`)
  and app version. Mappings and setup: [`DataBase-infrastructure/elastic/`](DataBase-infrastructure/elastic/README.md).
  Turn it off with `QUERY_LOGS_ENABLED=false`.

In Kibana, open Discover with the `Query spans (per DB call)` data view, or the "Spans of a trace" saved search
filtered by `traceId`.

### Read vs. write (admin login)

The UI is read-only. Write/edit endpoints live under `/api/admin/**` and need an admin login:

```bash
curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin"}'          # -> data.token
curl -H "Authorization: Bearer <token>" localhost:8080/api/admin/whoami
```

- Credentials come from `ADMIN_USERNAME` / `ADMIN_PASSWORD` (default `admin` / `admin`). A blank password turns login off.
- The token is a JWT (HS256) valid for 8 h, signed with `ADMIN_TOKEN_SECRET`. Without a secret, a random
  one is made at every start, so you log in again after a restart.
- Scripts can send `X-Admin-Key: <ADMIN_API_KEY>` instead, when that variable is set.
- Anything else on `/api/admin/**` gets 401. Accepted calls are logged with `user.id` = the admin user.

In Scalar: run `POST /api/auth/login`, copy `data.token`, and paste it under Authentication > `bearer`.
The code: `AuthController`, `api/security/AdminApiKeyFilter`, and `AdminTokenService` / `AdminKeyVerifier`
in `infrastructure/security`. To add a write endpoint, put a controller under `/api/admin` and annotate it
with `@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)` (see `AdminController`).
