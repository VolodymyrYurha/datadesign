# Elasticsearch structure

Elasticsearch is used **only for observability**, as agreed with the professor: every API request and every database call it makes is logged here, explored in Kibana, and analysed by the Spark job. Domain entities (courses, students, ...) are not indexed in Elasticsearch.

Sources of truth:

- Setup (ILM policy, index templates, data streams, Kibana objects): `DataBase-infrastructure/elastic/setup.sh`, run by the `elastic-init` and `kibana-init` compose services
- Templates: `DataBase-infrastructure/elastic/query-logs-template.json`, `query-spans-template.json`, `spark-analytics-template.json`
- Retention: `DataBase-infrastructure/elastic/ilm-query-logs.json`
- Writer: `BackEnd/dal/src/main/java/ch/usi/studysystem/dal/elastic/ElasticQueryLogSink.java` and `QueryLogDocuments.java`
- Spark job: `DataPipeline/spark/query_log_analytics.py`

## Overview

```mermaid
graph LR
    API["Spring Boot API"] -- "_bulk, 1 doc per request" --> QL[("query-logs<br/>data stream")]
    API -- "_bulk, 1 doc per DB call" --> QS[("query-spans<br/>data stream")]
    QL --> Spark["Spark job"]
    Spark -- "1 doc per run" --> SA[("spark-analytics<br/>index")]
    QL --> Kibana
    QS --> Kibana
    SA --> API
```

| Name | Kind | One document per | Retention |
|---|---|---|---|
| `query-logs` | Data stream | HTTP request, DB calls nested in `spans` | ILM `query-logs-policy` |
| `query-spans` | Data stream | DB call, flat, request fields copied in | ILM `query-logs-policy` |
| `spark-analytics` | Plain index | Spark job run | Kept forever |

All three use 1 primary shard, 0 replicas and `"dynamic": "strict"` mappings, so a document with an unknown field is rejected.

The API writes both data streams in one `_bulk` request on a single background thread with a bounded queue (`app.query-logs.queue-size`, default 2000). If Elasticsearch is slow or down, traces are dropped instead of slowing down responses. Logging can be turned off with `app.query-logs.enabled=false`. The writer does not trace its own writes.

## ILM policy `query-logs-policy`

| Phase | Action |
|---|---|
| hot | Roll over at 1 GB primary shard size or after 7 days |
| delete | Delete backing indices 30 days after rollover |

## Custom analyzer `query_text`

Both data streams define a `query_text` analyzer for the `query` field: a pattern tokenizer that keeps whole identifiers such as `$match`, `courses.programId` or `:Course` as single tokens, followed by lowercase. A search for `programs.programId` or `:REQUIRES` therefore finds the exact query shapes that use it.

## query-logs (one document per request)

| Field | Type | Notes |
|---|---|---|
| `@timestamp` | date | Request start |
| `traceId` | keyword | Also returned to the frontend for the query inspector |
| `http.method` | keyword | |
| `http.path` | keyword | Concrete path, e.g. `/api/courses/course:35278136` |
| `http.route` | keyword | Route template, e.g. `/api/courses/{id}` |
| `http.status` | short | |
| `http.query` | keyword | Raw query string |
| `request.body`, `response.body` | text | Full-text searchable |
| `durationMs` | long | Whole request |
| `outcome` | keyword | `success`, `client_error` (4xx), `server_error` (5xx) |
| `error.type` | keyword | |
| `error.message` | text, `.keyword` subfield | |
| `user.id` | keyword | `anonymous` when not logged in |
| `user.role` | keyword | `public` when not logged in, else e.g. `admin` |
| `client.ip` | ip | |
| `client.userAgent` | keyword | |
| `app.version` | keyword | |
| `spanCount` | integer | Number of DB calls |
| `dbs` | keyword (array) | Distinct DBs touched: `neo4j`, `mongodb`, `elasticsearch` |
| `dbDurationMs` | long | Sum of span durations |
| `spans` | nested | Same fields as a `query-spans` document's span part (below) |

Fields with a null value are left out of the document.

## query-spans (one document per DB call)

| Field | Type | Notes |
|---|---|---|
| `@timestamp` | date | Span start |
| `traceId` | keyword | Joins back to the `query-logs` document |
| `spanIndex` | integer | Order of the call within the request, from 0 |
| `db` | keyword | `neo4j`, `mongodb` or `elasticsearch` |
| `operation` | keyword | Name given by the repository, e.g. `insertStudentNode`, `nextSequence` |
| `query` | text (`query_text`), `.keyword` subfield | The raw Cypher, Mongo command or ES DSL |
| `queryHash` | keyword | First 8 bytes of SHA-256 of the whitespace-collapsed query, groups identical query shapes |
| `language` | keyword | `cypher`, `mongo` or `es-dsl` |
| `params` | flattened | Query parameters |
| `durationMs` | long | |
| `rows` | integer | Rows or documents returned or affected |
| `error` | text, `.keyword` subfield | |
| `success` | boolean | `error` is absent |
| `http.method`, `http.route` | keyword | Copied from the request |
| `http.status` | short | Copied from the request |
| `user.id` | keyword | Copied from the request |
| `app.version` | keyword | |

### Example

Illustrative values, shape as written by `QueryLogDocuments.java`. The `query-logs` document for an enrolment call:

```json
{
  "@timestamp": "2026-12-07T14:20:11.512Z",
  "traceId": "8f3c2a9e1b7d4c05",
  "http": { "method": "POST", "path": "/api/admin/students/student:2/courses",
            "route": "/api/admin/students/{id}/courses", "status": 201 },
  "request": { "body": "{\"courseId\":\"course:35278136\",\"semester\":\"2026-spring\"}" },
  "durationMs": 41,
  "outcome": "success",
  "user": { "id": "admin", "role": "admin" },
  "client": { "ip": "172.18.0.1", "userAgent": "Mozilla/5.0 ..." },
  "app": { "version": "dev" },
  "spanCount": 2,
  "dbs": ["mongodb", "neo4j"],
  "dbDurationMs": 23,
  "spans": [
    { "@timestamp": "2026-12-07T14:20:11.520Z", "spanIndex": 0, "db": "mongodb", "operation": "addStudentCourse",
      "query": "db.students.updateOne({ _id: \"student:2\" }, { $push: { courses: { ... } } })",
      "queryHash": "4a1f0c9b2e7d3a61", "language": "mongo", "durationMs": 9, "rows": 1, "success": true },
    { "@timestamp": "2026-12-07T14:20:11.531Z", "spanIndex": 1, "db": "neo4j", "operation": "enrolInCourse",
      "query": "MATCH (s:Student {id: $studentId}), (c:Course {id: $courseId}) MERGE (s)-[t:TOOK]->(c) ...",
      "queryHash": "c07e55d18a92b4f3", "language": "cypher",
      "params": { "studentId": "student:2", "courseId": "course:35278136", "semester": "2026-spring" },
      "durationMs": 14, "rows": 1, "success": true }
  ]
}
```

Each element of `spans` is also written as its own `query-spans` document, with `traceId`, `http.method`, `http.route`, `http.status`, `user.id` and `app.version` copied in.

## spark-analytics (one document per Spark run)

The Spark job reads `query-logs`, runs Spark SQL / RDD aggregations, and writes one summary document with `runId` as the `_id`. The API reads the latest run for the analytics page.

| Field | Type | Notes |
|---|---|---|
| `runId` | keyword | `<yyyyMMddTHHmmssZ>-<6 hex>` |
| `@timestamp` | date | Run start |
| `durationMs` | long | Whole job |
| `sparkVersion` | keyword | |
| `master` | keyword | e.g. `local[*]` or `spark://spark-master:7077` |
| `source` | keyword | Index read, `query-logs` |
| `input.requests` | long | Request documents read |
| `input.spans` | long | Spans after exploding `spans` |
| `input.loadMs` | double | |
| `sections` | object, `enabled: false` | Stored but not indexed, so its free-form shape never breaks the strict mapping |

`sections` keys: `overview`, `databases`, `endpoints`, `slowQueries`, `repeatedQueries`, `readsVsWrites`, `statusCodes`, `errors`, `writeSaga`, `timeline` (plus `bucketSeconds`), `rddVsDataFrame`, `formats`. Most sections have the shape:

```json
{ "code": "SELECT ... FROM requests ...", "language": "spark-sql", "ms": 182, "rows": [ { "...": "..." } ] }
```

`rddVsDataFrame` holds the same per-DB aggregation done with an RDD and with a DataFrame (`rdd.code`, `rdd.ms`, `dataframe.code`, `dataframe.ms`, `same`, `rows`). `formats` compares writing and reading the data as different file formats (`rows[]` of `{ format, bytes, writeMs, readAggMs }`).

## Kibana saved objects

Imported by `setup.sh` from `kibana/saved-objects.ndjson`:

| Type | Id | Title |
|---|---|---|
| Data view | `query-logs` | Query logs (per request), `query-logs*` |
| Data view | `query-spans` | Query spans (per DB call), `query-spans*` |
| Saved search | `spans-of-a-trace` | Spans of a trace: all DB calls of one request, open it with a `traceId` filter |
