# Spark 3.5 (Scala 2.12, Java 17, Python 3) + the Elasticsearch connector, running query_log_analytics.py.
# The connector JAR must match Spark's Scala version (_2.12) and is baked into Spark's classpath here, so the
# job needs no --packages download at run time.
FROM apache/spark:3.5.9-java17-python3

ARG ES_SPARK_VERSION=9.4.5
USER root
ADD --chmod=644 https://repo1.maven.org/maven2/org/elasticsearch/elasticsearch-spark-30_2.12/${ES_SPARK_VERSION}/elasticsearch-spark-30_2.12-${ES_SPARK_VERSION}.jar /opt/spark/jars/
COPY --chmod=755 run.sh /opt/spark-job/run.sh
COPY query_log_analytics.py /opt/spark-job/
RUN mkdir -p /data/spark && chown -R spark:spark /data/spark
USER spark
WORKDIR /opt/spark-job
ENTRYPOINT ["/opt/spark-job/run.sh"]
