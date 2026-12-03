#!/bin/sh
# Runs the Spark job now, then again every SPARK_INTERVAL_MINUTES (0 or "once" = run once and exit).
#   docker compose exec spark /opt/spark-job/run.sh once     # extra run on demand
set -u
INTERVAL="${SPARK_INTERVAL_MINUTES:-15}"
[ "${1:-}" = "once" ] && INTERVAL=0

submit() {
  /opt/spark/bin/spark-submit --master "${SPARK_MASTER:-local[*]}" --driver-memory "${SPARK_DRIVER_MEMORY:-1g}" \
    /opt/spark-job/query_log_analytics.py || echo "[spark] run failed, retrying at the next interval"
}

submit
while [ "$INTERVAL" != "0" ]; do
  sleep "$((INTERVAL * 60))"
  submit
done
