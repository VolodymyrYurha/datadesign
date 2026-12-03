# Spark: analytics over the query logs (level 3)

`query_log_analytics.py` is a PySpark job that reads the backend's query logs from Elasticsearch, analyses them
with Spark SQL and writes the results back to Elasticsearch. The **Analytics** page in the app shows the latest run.

```
Elasticsearch query-logs ──(elasticsearch-spark connector)──> DataFrames: requests, spans (explode of nested spans)
        ──Spark SQL──> overview, databases, endpoints, slowQueries, repeatedQueries, timeline
        ──RDD + DataFrame──> rddVsDataFrame          ──JSON + Parquet files──> formats
        ──(same connector)──> Elasticsearch spark-analytics (1 doc per run) ──> GET /api/analytics ──> Analytics page
```

| Section | Question | Spark feature |
|---|---|---|
| `overview` | Requests, error rate, p50/p95/p99, share of time spent in DBs | `percentile_approx` |
| `databases` | Calls, avg/p95/max latency and total time per DB | `explode` of the nested spans + `GROUP BY` |
| `endpoints` | Per route template: volume, latency, errors, DB calls per request | `GROUP BY` |
| `slowQueries` | Query shapes (`queryHash`) ranked by total time, with the routes that run them | `collect_set` |
| `repeatedQueries` | N+1: the same query shape run more than once inside one request | CTE, two-level `GROUP BY` + `HAVING` |
| `readsVsWrites` | Reads (GET) vs writes (POST/PUT/PATCH/DELETE) vs logins (`/api/auth/*`): latency, errors, DB calls, how many stores one request touches | `GROUP BY` over a derived column |
| `statusCodes` | Requests per HTTP status (200, 400, 404, 409, 500, 503, ...) | `GROUP BY` |
| `errors` | The 4xx/5xx requests per endpoint, with the exception type of the latest one | `max_by` |
| `writeSaga` | Admin writes (Mongo then Neo4j): committed, rejected, rolled back (`compensate:*` spans, 503), inconsistent (undo failed, 500) | CTE per request + `LEFT JOIN` back to the requests |
| `timeline` | Requests/errors/p95 per time bucket and a 3-bucket moving average | window function `AVG() OVER (ROWS BETWEEN 2 PRECEDING ...)` |
| `rddVsDataFrame` | Per-DB calls/time computed with the RDD API and with DataFrames, timed, results compared | RDD `map` / `reduceByKey` |
| `formats` | The request table written as JSON and as Parquet: size, write time, read + aggregate time | Parquet |

Each section stores the SQL/code that produced it, so the page can show it (the **Spark SQL** button on each card).

## .NET analogies

- **DataFrame** = EF `IQueryable`: built lazily, optimised (Catalyst), runs on `.collect()` (your `ToList()`).
- **RDD** = LINQ-to-Objects spread over partitions like PLINQ: `map` = `Select`, `reduceByKey` = `GroupBy` + `Aggregate`.
- **Parquet** = a compressed column-store file, close to a columnstore index.
- **`local[*]`** = one JVM using every CPU core; no cluster needed for our data size.
- The **connector JAR** is like a NuGet package with a native dependency: it must match Spark's Scala version
  (`elasticsearch-spark-30_2.12` for Spark 3.5), which is why the image pins both.

## Run it

It is the `spark` service in `DataBase-infrastructure/docker-compose.yml`, so `docker compose up -d --build` starts
it. It runs once at start and then every `SPARK_INTERVAL_MINUTES` (default 15).

```bash
docker compose exec spark /opt/spark-job/run.sh once     # extra run now
docker compose logs -f spark                             # "[spark] ... written to spark-analytics"
docker compose up -d --build spark                       # after changing the job
```

The Spark UI is at http://localhost:4040 while a run is in progress (about 15 s).
Results: `curl -s 'localhost:9200/spark-analytics/_search?size=1&sort=@timestamp:desc'`.

| Env var | Default | |
|---|---|---|
| `ES_NODES` / `ES_PORT` | `localhost` / `9200` | Elasticsearch (`elasticsearch` inside compose) |
| `SOURCE_INDEX` / `TARGET_INDEX` | `query-logs` / `spark-analytics` | |
| `SPARK_INTERVAL_MINUTES` | `15` | `0` = run once and exit |
| `SPARK_DRIVER_MEMORY` | `1g` | |
| `SPARK_WORK_DIR` | `/data/spark` (volume) | Where the JSON/Parquet snapshots go |

The `spark-analytics` index and its template are created by `elastic-init` (`DataBase-infrastructure/elastic/setup.sh`).
