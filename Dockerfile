# syntax=docker/dockerfile:1
# Single image: backend and playground in one container, for low-cost hosting with one instance.
# nginx listens on PORT, serves the playground and proxies to the backend on 127.0.0.1:BACKEND_PORT.
# Data in /data (AGENT_STORE=memory) or in PostgreSQL (AGENT_STORE=postgres). See docs/deployment.md.

# --- build: the Spring Boot jar --------------------------------------------------------
FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS backend
WORKDIR /workspace
COPY backend/gradlew backend/settings.gradle backend/build.gradle ./
COPY backend/gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY backend/src src
RUN ./gradlew --no-daemon bootJar -x test \
    && find build/libs -name '*.jar' ! -name '*-plain.jar' -exec cp {} /workspace/app.jar \;

# --- build: static files of the playground ---------------------------------------------
FROM node:26-alpine@sha256:5f34ae846dc28d3666d2929d94301a3cf79ca946c36f467525ee869dfb171e33 AS frontend
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ .
RUN npm run build

# --- runtime: JRE + nginx, non-root -----------------------------------------------------
FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
# Security fixes published after the base image. pebble (Canonical's service manager) comes with the image, is not
# used here and brings its own Go libraries
RUN apt-get update \
    && apt-get upgrade -y \
    && apt-get install -y --no-install-recommends nginx gettext-base curl \
    && rm -rf /var/lib/apt/lists/* /etc/nginx/sites-enabled/* /usr/bin/pebble \
    && useradd --system --uid 10001 --home-dir /app --shell /usr/sbin/nologin app \
    && mkdir -p /app /data && chown -R app:app /app /data
WORKDIR /app
COPY --from=backend --chown=app:app /workspace/app.jar app.jar
COPY --from=frontend /app/dist /usr/share/nginx/html
COPY docker/single/nginx.conf.template /etc/agent-server/nginx.conf.template
COPY frontend/docker/security-headers.conf /etc/nginx/security-headers.conf
COPY --chmod=755 docker/single/entrypoint.sh /usr/local/bin/entrypoint.sh
# Files checked out on Windows may have CRLF
RUN sed -i 's/\r$//' /etc/agent-server/nginx.conf.template /etc/nginx/security-headers.conf /usr/local/bin/entrypoint.sh
USER app
ENV PORT=8080 \
    BACKEND_PORT=8081 \
    AGENT_DATA_DIR=/data \
    AGENT_PLAYGROUND_KEY_GENERATE=false \
    JAVA_OPTS="-XX:MaxRAMPercentage=60"
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 \
    CMD curl -fs "http://127.0.0.1:${PORT}/health" || exit 1
ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
