"""
Spark analytics over the query logs (assignment level 3).

Reads the `query-logs` data stream from Elasticsearch (one document per HTTP request, DB calls nested in
`spans`), computes analytics that the Logs page cannot get from a single Elasticsearch aggregation, and writes
one result document per run to the `spark-analytics` index. The backend serves the latest run at
GET /api/analytics and the frontend shows it on the Analytics page.

    Elasticsearch query-logs  --(elasticsearch-spark connector)-->  Spark DataFrames  --SQL-->  results
    results  --(same connector)-->  Elasticsearch spark-analytics  -->  API  -->  Analytics page

.NET analogies: a DataFrame is an EF `IQueryable` (lazy, optimised, runs on `.collect()` like `ToList()`),
an RDD is LINQ-to-Objects spread over partitions like PLINQ, Parquet is a columnstore file.

Run inside the `spark` compose service (see README.md), or locally:
    spark-submit --packages org.elasticsearch:elasticsearch-spark-30_2.12:9.4.5 query_log_analytics.py
"""

from __future__ import annotations

import json
import math
import os
import shutil
import time
import uuid
from datetime import datetime, timezone
from decimal import Decimal

from pyspark.sql import DataFrame, SparkSession
from pyspark.sql import functions as F

ES_NODES = os.getenv("ES_NODES", "localhost")
ES_PORT = os.getenv("ES_PORT", "9200")
SOURCE_INDEX = os.getenv("SOURCE_INDEX", "query-logs")
TARGET_INDEX = os.getenv("TARGET_INDEX", "spark-analytics")
WORK_DIR = os.getenv("SPARK_WORK_DIR", "/tmp/spark-analytics")
TOP = 15

# Fields of query-logs the job reads. The request/response bodies and the free-form span params are left
# out: they are big, and nothing here aggregates them.
REQUEST_FIELDS = "@timestamp,traceId,http.method,http.route,http.path,http.status,durationMs,outcome,error.type,user.role,dbs,spanCount,dbDurationMs"
SPAN_FIELDS = "spans.spanIndex,spans.db,spans.operation,spans.query,spans.queryHash,spans.language,spans.durationMs,spans.rows,spans.success"

# ---------------------------------------------------------------------------------------------------------------
# The analytics, as Spark SQL over two temp views:
#   requests  one row per HTTP request (kind = auth for /api/auth/*, else write for POST/PUT/PATCH/DELETE, else read)
#   spans     one row per DB call (explode of requests.spans), with the request's traceId/route copied in
# The SQL text is stored next to each result, so the page can show the exact query that produced it.
# ---------------------------------------------------------------------------------------------------------------

SQL = {
    "overview": """
SELECT count(*)                                            AS requests,
       sum(CASE WHEN outcome <> 'success' THEN 1 ELSE 0 END) AS errors,
       avg(durationMs)                                     AS avgMs,
       percentile_approx(durationMs, 0.5)                  AS p50Ms,
       percentile_approx(durationMs, 0.95)                 AS p95Ms,
       percentile_approx(durationMs, 0.99)                 AS p99Ms,
       max(durationMs)                                     AS maxMs,
       sum(spanCount)                                      AS dbCalls,
       sum(dbDurationMs) / greatest(sum(durationMs), 1)    AS dbShare,
       count(DISTINCT route)                               AS endpoints,
       min(ts)                                             AS fromTs,
       max(ts)                                             AS toTs
FROM requests""",
    "databases": """
SELECT db,
       count(*)                               AS calls,
       avg(durationMs)                        AS avgMs,
       percentile_approx(durationMs, 0.95)    AS p95Ms,
       max(durationMs)                        AS maxMs,
       sum(durationMs)                        AS totalMs,
       sum(CASE WHEN success THEN 0 ELSE 1 END) AS errors,
       avg(rows)                              AS avgRows,
       count(DISTINCT traceId)                AS requests
FROM spans
GROUP BY db
ORDER BY calls DESC""",
    "endpoints": """
SELECT method, route,
       count(*)                                              AS requests,
       avg(durationMs)                                       AS avgMs,
       percentile_approx(durationMs, 0.95)                   AS p95Ms,
       max(durationMs)                                       AS maxMs,
       avg(CASE WHEN outcome <> 'success' THEN 1.0 ELSE 0.0 END) AS errorRate,
       avg(spanCount)                                        AS avgDbCalls,
       sum(dbDurationMs) / greatest(sum(durationMs), 1)      AS dbShare
FROM requests
GROUP BY method, route
ORDER BY requests DESC
LIMIT 25""",
    "slowQueries": """
SELECT queryHash, db, operation, language,
       first(query)                          AS query,
       count(*)                              AS calls,
       avg(durationMs)                       AS avgMs,
       percentile_approx(durationMs, 0.95)   AS p95Ms,
       max(durationMs)                       AS maxMs,
       sum(durationMs)                       AS totalMs,
       avg(rows)                             AS avgRows,
       collect_set(route)                    AS routes
FROM spans
WHERE queryHash IS NOT NULL
GROUP BY queryHash, db, operation, language
ORDER BY totalMs DESC
LIMIT 15""",
    # N+1 detection: the same query shape run more than once inside ONE request. Needs a group-by over
    # (trace, query) and then over the result, which is one Spark SQL query but not one ES aggregation.
    "repeatedQueries": """
WITH per_trace AS (
  SELECT traceId, route, queryHash, db, operation,
         count(*) AS runs, sum(durationMs) AS ms
  FROM spans
  WHERE queryHash IS NOT NULL
  GROUP BY traceId, route, queryHash, db, operation
  HAVING count(*) > 1
)
SELECT route, db, operation, queryHash,
       count(*)   AS requests,
       avg(runs)  AS avgRuns,
       max(runs)  AS maxRuns,
       avg(ms)    AS avgMs
FROM per_trace
GROUP BY route, db, operation, queryHash
ORDER BY requests * avgRuns DESC
LIMIT 15""",
    # Reads vs writes side by side. `stores` = how many databases one request touched: an admin write goes to
    # MongoDB and then Neo4j, so it should show 2.
    "readsVsWrites": """
SELECT kind,
       count(*)                                                  AS requests,
       avg(durationMs)                                           AS avgMs,
       percentile_approx(durationMs, 0.95)                       AS p95Ms,
       avg(CASE WHEN outcome <> 'success' THEN 1.0 ELSE 0.0 END) AS errorRate,
       avg(spanCount)                                            AS avgDbCalls,
       avg(stores)                                               AS avgStores,
       avg(CASE WHEN stores > 1 THEN 1.0 ELSE 0.0 END)           AS multiStoreShare,
       sum(dbDurationMs) / greatest(sum(durationMs), 1)          AS dbShare,
       count(DISTINCT route)                                     AS endpoints
FROM requests
GROUP BY kind
ORDER BY kind""",
    # Every status code, then the 4xx/5xx ones per endpoint with the exception type the backend logged.
    # max_by(x, ts) = the value of x on the newest row, like OrderByDescending(ts).First().x in LINQ.
    "statusCodes": """
SELECT status, outcome,
       count(*)              AS requests,
       count(DISTINCT route) AS endpoints
FROM requests
GROUP BY status, outcome
ORDER BY status""",
    "errors": """
SELECT status, outcome, method, route,
       count(*)                   AS requests,
       avg(durationMs)            AS avgMs,
       max_by(errorType, ts)      AS lastErrorType,
       max(ts)                    AS lastSeen
FROM requests
WHERE status >= 400
GROUP BY status, outcome, method, route
ORDER BY requests DESC
LIMIT 25""",
    # The admin write saga: MongoDB first, then Neo4j; if Neo4j fails the Mongo change is undone by spans named
    # `compensate:<op>`. Per request: rolled back = an undo ran and worked (503), inconsistent = an undo failed
    # (500). A per-request GROUP BY over the spans, joined back to the requests: two levels, one statement.
    "writeSaga": """
WITH per_trace AS (
  SELECT traceId,
         count(DISTINCT db)                                                          AS stores,
         sum(CASE WHEN operation LIKE 'compensate:%' THEN 1 ELSE 0 END)              AS undoSteps,
         sum(CASE WHEN operation LIKE 'compensate:%' AND NOT success THEN 1 ELSE 0 END) AS failedUndo,
         sum(CASE WHEN NOT success AND operation NOT LIKE 'compensate:%' THEN 1 ELSE 0 END) AS failedSteps
  FROM spans
  GROUP BY traceId
)
SELECT r.method, r.route,
       count(*)                                                                    AS requests,
       sum(CASE WHEN r.status < 400 THEN 1 ELSE 0 END)                             AS committed,
       sum(CASE WHEN r.status >= 400 AND r.status < 500 THEN 1 ELSE 0 END)          AS rejected,
       sum(CASE WHEN p.undoSteps > 0 AND p.failedUndo = 0 THEN 1 ELSE 0 END)       AS rolledBack,
       sum(CASE WHEN p.failedUndo > 0 THEN 1 ELSE 0 END)                           AS inconsistent,
       sum(CASE WHEN r.status >= 500 AND coalesce(p.undoSteps, 0) = 0 THEN 1 ELSE 0 END) AS failed,
       avg(coalesce(p.stores, 0))                                                  AS avgStores,
       avg(r.spanCount)                                                            AS avgDbCalls,
       avg(r.durationMs)                                                           AS avgMs,
       percentile_approx(r.durationMs, 0.95)                                       AS p95Ms
FROM requests r
LEFT JOIN per_trace p ON p.traceId = r.traceId
WHERE r.kind = 'write' AND r.route LIKE '/api/admin/%'
GROUP BY r.method, r.route
ORDER BY requests DESC""",
    # Time buckets + a window function: the moving average over the previous 3 buckets (OVER ... ROWS BETWEEN),
    # like a T-SQL windowed AVG.
    "timeline": """
WITH buckets AS (
  SELECT timestamp_seconds(floor(unix_timestamp(ts) / {bucket_s}) * {bucket_s}) AS bucket,
         count(*)                                               AS requests,
         sum(CASE WHEN outcome <> 'success' THEN 1 ELSE 0 END)  AS errors,
         avg(durationMs)                                        AS avgMs,
         percentile_approx(durationMs, 0.95)                    AS p95Ms
  FROM requests
  GROUP BY 1
)
SELECT bucket, requests, errors, avgMs, p95Ms,
       avg(avgMs) OVER (ORDER BY bucket ROWS BETWEEN 2 PRECEDING AND CURRENT ROW) AS movingAvgMs
FROM buckets
ORDER BY bucket""",
}

RDD_CODE = """spans.rdd
  .map(lambda s: (s.db, (1, s.durationMs)))                  # Select(s => (s.db, (1, ms)))
  .reduceByKey(lambda a, b: (a[0] + b[0], a[1] + b[1]))      # GroupBy(db).Aggregate(sum)
  .mapValues(lambda v: (v[0], v[1], v[1] / v[0]))            # calls, totalMs, avgMs
  .collect()"""

DATAFRAME_CODE = """spans.groupBy("db")
  .agg(F.count("*").alias("calls"), F.sum("durationMs").alias("totalMs"), F.avg("durationMs").alias("avgMs"))
  .collect()"""

FORMAT_CODE = """snapshot.write.mode("overwrite").json(path)       # row-based text
snapshot.write.mode("overwrite").parquet(path)    # columnar, compressed
spark.read.<format>(path).groupBy("route").agg(F.avg("durationMs")).collect()"""


# ---------------------------------------------------------------------------------------------------------------


def spark_session() -> SparkSession:
    return (
        SparkSession.builder.appName("query-log-analytics")
        .config("es.nodes", ES_NODES)
        .config("es.port", ES_PORT)
        .config("es.nodes.wan.only", "true")  # single-node docker ES: talk to the given host only
        .config("spark.sql.session.timeZone", "UTC")
        .config("spark.ui.showConsoleProgress", "false")
        .getOrCreate()
    )


def read_requests(spark: SparkSession) -> DataFrame:
    """query-logs as a DataFrame. `spans` is a nested field, so the connector already reads it as an array of
    structs; `dbs` is a plain keyword that holds several values, which the connector must be told."""
    return (
        spark.read.format("org.elasticsearch.spark.sql")
        .option("es.read.field.include", f"{REQUEST_FIELDS},{SPAN_FIELDS}")
        .option("es.read.field.as.array.include", "dbs")
        .option("es.index.read.missing.as.empty", "true")
        .load(SOURCE_INDEX)
    )


def prepare(raw: DataFrame) -> tuple[DataFrame, DataFrame]:
    """Flattens the ES documents into the `requests` and `spans` tables the SQL above uses."""
    requests = raw.select(
        F.col("`@timestamp`").cast("timestamp").alias("ts"),
        "traceId",
        F.col("http.method").alias("method"),
        F.coalesce(F.col("http.route"), F.col("http.path")).alias("route"),
        F.col("http.status").cast("int").alias("status"),
        F.col("durationMs").cast("long").alias("durationMs"),
        "outcome",
        F.when(F.coalesce(F.col("http.route"), F.col("http.path")).startswith("/api/auth/"), "auth")
        .when(F.upper(F.col("http.method")).isin("POST", "PUT", "PATCH", "DELETE"), "write")
        .otherwise("read")
        .alias("kind"),
        F.col("error.type").alias("errorType"),
        F.coalesce(F.col("user.role"), F.lit("public")).alias("role"),
        F.greatest(F.size(F.col("dbs")), F.lit(0)).alias("stores"),  # size(null) is -1
        F.coalesce(F.col("spanCount"), F.lit(0)).cast("int").alias("spanCount"),
        F.coalesce(F.col("dbDurationMs"), F.lit(0)).cast("long").alias("dbDurationMs"),
        "spans",
    )
    spans = requests.select("traceId", "route", "ts", F.explode_outer("spans").alias("s")).where(F.col("s").isNotNull()).select(
        "traceId",
        "route",
        F.col("s.db").alias("db"),
        F.col("s.operation").alias("operation"),
        F.col("s.query").alias("query"),
        F.col("s.queryHash").alias("queryHash"),
        F.col("s.language").alias("language"),
        F.col("s.durationMs").cast("long").alias("durationMs"),
        F.col("s.rows").cast("long").alias("rows"),
        F.coalesce(F.col("s.success"), F.lit(True)).alias("success"),
    )
    return requests.drop("spans"), spans


def bucket_seconds(from_ts: datetime | None, to_ts: datetime | None) -> int:
    """Picks a bucket width so the timeline has at most ~48 bars."""
    if from_ts is None or to_ts is None:
        return 3600
    span = max((to_ts - from_ts).total_seconds(), 1)
    for minutes in (1, 5, 15, 30, 60, 180, 360, 720, 1440):
        if span / (minutes * 60) <= 48:
            return minutes * 60
    return 1440 * 60 * math.ceil(span / (1440 * 60 * 48))


def timed(fn):
    start = time.perf_counter()
    value = fn()
    return value, round((time.perf_counter() - start) * 1000, 1)


def rows(df: DataFrame) -> list[dict]:
    return [clean(r.asDict(recursive=True)) for r in df.collect()]


def clean(value):
    """Spark values -> JSON values: timestamps as ISO strings, floats rounded, NaN as null."""
    if isinstance(value, dict):
        return {k: clean(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [clean(v) for v in value]
    if isinstance(value, datetime):
        ts = value if value.tzinfo else value.replace(tzinfo=timezone.utc)
        return ts.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")
    if isinstance(value, Decimal):  # avg() over integers in SQL returns DECIMAL
        value = float(value)
    if isinstance(value, float):
        return None if math.isnan(value) or math.isinf(value) else round(value, 3)
    return value


def section(spark: SparkSession, sql: str) -> dict:
    result, ms = timed(lambda: rows(spark.sql(sql)))
    return {"code": sql.strip(), "language": "spark-sql", "ms": ms, "rows": result}


def rdd_vs_dataframe(spans: DataFrame) -> dict:
    """The same per-DB aggregation twice: with the RDD API (functional, row by row) and with DataFrames."""

    def with_rdd():
        out = (
            spans.select("db", "durationMs").rdd
            .map(lambda s: (s.db, (1, s.durationMs or 0)))
            .reduceByKey(lambda a, b: (a[0] + b[0], a[1] + b[1]))
            .mapValues(lambda v: (v[0], v[1], v[1] / v[0]))
            .collect()
        )
        return {db: {"calls": c, "totalMs": t, "avgMs": round(a, 3)} for db, (c, t, a) in out}

    def with_dataframe():
        out = spans.groupBy("db").agg(
            F.count("*").alias("calls"), F.sum("durationMs").alias("totalMs"), F.avg("durationMs").alias("avgMs")
        ).collect()
        return {r.db: {"calls": r.calls, "totalMs": r.totalMs or 0, "avgMs": round(r.avgMs or 0, 3)} for r in out}

    rdd, rdd_ms = timed(with_rdd)
    df, df_ms = timed(with_dataframe)
    return {
        "rdd": {"code": RDD_CODE, "ms": rdd_ms},
        "dataframe": {"code": DATAFRAME_CODE, "ms": df_ms},
        "same": rdd == df,
        "rows": [{"db": db, **v} for db, v in sorted(df.items(), key=lambda kv: -kv[1]["calls"])],
    }


def dir_size(path: str) -> int:
    return sum(os.path.getsize(os.path.join(d, f)) for d, _, files in os.walk(path) for f in files if not f.startswith((".", "_")))


def formats(spark: SparkSession, requests: DataFrame) -> dict:
    """Writes the request snapshot as JSON and as Parquet, then reads each back and runs the same aggregation."""
    result = []
    for fmt in ("json", "parquet"):
        path = os.path.join(WORK_DIR, f"requests.{fmt}")
        shutil.rmtree(path, ignore_errors=True)
        _, write_ms = timed(lambda: getattr(requests.write.mode("overwrite"), fmt)(path))
        _, read_ms = timed(
            lambda: getattr(spark.read, fmt)(path).groupBy("route").agg(F.avg("durationMs")).collect()
        )
        result.append({"format": fmt, "bytes": dir_size(path), "writeMs": write_ms, "readAggMs": read_ms})
    return {"code": FORMAT_CODE, "rows": result}


def write_result(spark: SparkSession, doc: dict) -> None:
    """One document per run, written back through the same connector. `es.input.json`: each RDD value already IS
    the JSON document, so the connector sends it as is (with `runId` as the document _id)."""
    (
        spark.sparkContext.parallelize([(None, json.dumps(doc))])
        .saveAsNewAPIHadoopFile(
            path="-",
            outputFormatClass="org.elasticsearch.hadoop.mr.EsOutputFormat",
            keyClass="org.apache.hadoop.io.NullWritable",
            valueClass="org.elasticsearch.hadoop.mr.LinkedMapWritable",
            conf={
                "es.nodes": ES_NODES,
                "es.port": ES_PORT,
                "es.nodes.wan.only": "true",
                "es.resource": TARGET_INDEX,
                "es.input.json": "yes",
                "es.mapping.id": "runId",
            },
        )
    )


def run() -> dict:
    started = time.perf_counter()
    started_at = datetime.now(timezone.utc)
    spark = spark_session()
    spark.sparkContext.setLogLevel("WARN")

    raw = read_requests(spark)
    requests, spans = prepare(raw)
    requests = requests.cache()
    spans = spans.cache()
    (n_requests, n_spans), load_ms = timed(lambda: (requests.count(), spans.count()))
    requests.createOrReplaceTempView("requests")
    spans.createOrReplaceTempView("spans")
    print(f"[spark] {n_requests} requests, {n_spans} DB calls loaded from {SOURCE_INDEX} in {load_ms} ms")

    sections: dict = {}
    if n_requests > 0:
        sections["overview"] = section(spark, SQL["overview"])
        o = sections["overview"]["rows"][0]
        parse = lambda s: datetime.fromisoformat(s.replace("Z", "+00:00")) if s else None  # noqa: E731
        bucket_s = bucket_seconds(parse(o["fromTs"]), parse(o["toTs"]))
        for name in ("databases", "endpoints", "slowQueries", "repeatedQueries", "readsVsWrites", "statusCodes", "errors", "writeSaga"):
            sections[name] = section(spark, SQL[name])
        sections["timeline"] = section(spark, SQL["timeline"].format(bucket_s=bucket_s))
        sections["timeline"]["bucketSeconds"] = bucket_s
        sections["rddVsDataFrame"] = rdd_vs_dataframe(spans)
        sections["formats"] = formats(spark, requests)

    doc = {
        "runId": f"{started_at:%Y%m%dT%H%M%SZ}-{uuid.uuid4().hex[:6]}",
        "@timestamp": clean(started_at),
        "durationMs": round((time.perf_counter() - started) * 1000),
        "sparkVersion": spark.version,
        "master": spark.sparkContext.master,
        "source": SOURCE_INDEX,
        "input": {"requests": n_requests, "spans": n_spans, "loadMs": load_ms},
        "sections": sections,
    }
    write_result(spark, doc)
    print(f"[spark] run {doc['runId']} written to {TARGET_INDEX} in {doc['durationMs']} ms")
    spark.stop()
    return doc


if __name__ == "__main__":
    run()
