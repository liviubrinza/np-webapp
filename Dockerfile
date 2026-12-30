# syntax=docker/dockerfile:1

# --- Build stage: compile and package the executable jar ---
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src src
# Tests run in CI (pr-tests.yml), not on every image build. The cache mount keeps downloaded
# dependencies between builds.
RUN --mount=type=cache,target=/root/.m2 mvn -B clean package -DskipTests

# --- Runtime stage: JRE only ---
FROM eclipse-temurin:25-jre
RUN groupadd --system app && useradd --system --gid app --home-dir /app app \
    && mkdir -p /data/persistent /data/logs && chown -R app:app /data
WORKDIR /app
COPY --from=build /workspace/target/*.jar app.jar
USER app
ENV SPRING_PROFILES_ACTIVE=docker
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
