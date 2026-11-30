# Build stage: the official Maven image already has Maven, so the build does not depend on ./mvnw downloading it.
# (./mvnw picks the .tar.gz distribution when `unzip` is missing, as in eclipse-temurin, and that file is not
# on Maven Central for 3.9.11, so the build failed with "wget: Failed to fetch ...tar.gz".)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
# Dependencies come from a Maven Central mirror (docker/maven-settings.xml) because Central answers a burst of
# downloads with "429 Too Many Requests". The cache mount keeps them between builds (like the NuGet package cache).
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -s docker/maven-settings.xml package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/api/target/study-system-api.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
