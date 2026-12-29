# syntax=docker/dockerfile:1

# --- build: compile the Spring Boot jar ------------------------------------------------
FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build
WORKDIR /workspace
# Gradle wrapper and build scripts first, so dependencies are cached while only src changes
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY src src
RUN ./gradlew --no-daemon bootJar -x test \
    && find build/libs -name '*.jar' ! -name '*-plain.jar' -exec cp {} /workspace/app.jar \;

# --- runtime: JRE only, non-root, data in a volume -------------------------------------
FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
# curl is for the healthcheck: the Java 25 image does not bring it
# Security fixes published after the base image. pebble (Canonical's service manager) comes with the image, is not
# used here and brings its own Go libraries
RUN apt-get update \
    && apt-get upgrade -y \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* /usr/bin/pebble
# A new volume takes the owner of the folder it is mounted on: data and the playground key's folder belong to app
RUN useradd --system --uid 10001 --home-dir /app --shell /usr/sbin/nologin app \
    && mkdir -p /app/data /app/playground-key && chown -R app:app /app
WORKDIR /app
COPY --from=build --chown=app:app /workspace/app.jar app.jar
USER app
# In production the backend accepts only AGENT_API_KEYS; the compose turns the playground key back on.
# Inside the container the port stays 8080 (backend:8080 for other containers); platforms override it with PORT
ENV AGENT_DATA_DIR=/app/data \
    AGENT_PLAYGROUND_KEY_GENERATE=false \
    PORT=8080
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 \
    CMD curl -fs "http://localhost:${PORT:-8080}/health" || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
