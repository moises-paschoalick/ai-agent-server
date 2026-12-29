# --- build: static files of the playground ------------------------------------------------
FROM node:26-alpine@sha256:5f34ae846dc28d3666d2929d94301a3cf79ca946c36f467525ee869dfb171e33 AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# --- runtime: nginx serves the build and proxies /api to the backend with the API key -------
FROM nginx:1.31-alpine@sha256:25a0ee122bb000ec1286aa01f6dd34c8e01fb1a2c730e723398c513093cdc2c8
# Security fixes published after the base image
RUN apk upgrade --no-cache
# nginx's entrypoint renders /etc/nginx/templates/*.template with these variables (envsubst);
# NGINX_ENTRYPOINT_LOCAL_RESOLVERS makes it also give the container's DNS servers as NGINX_LOCAL_RESOLVERS
# Without AGENT_PLAYGROUND_KEY (one of the backend's AGENT_API_KEYS), the key the backend generated is read from AGENT_PLAYGROUND_KEY_FILE (a read-only volume)
ENV PORT=80 \
    BACKEND_URL=http://backend:8080 \
    AGENT_PLAYGROUND_KEY= \
    AGENT_PLAYGROUND_KEY_FILE=/run/playground-key/playground.key \
    NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY docker/security-headers.conf /etc/nginx/security-headers.conf
COPY docker/10-playground-key.envsh /docker-entrypoint.d/10-playground-key.envsh
COPY docker/15-login.sh /docker-entrypoint.d/15-login.sh
# Files checked out on Windows may have CRLF and no execute permission
RUN sed -i 's/\r$//' /etc/nginx/templates/default.conf.template /etc/nginx/security-headers.conf /docker-entrypoint.d/10-playground-key.envsh \
        /docker-entrypoint.d/15-login.sh \
    && chmod +x /docker-entrypoint.d/10-playground-key.envsh /docker-entrypoint.d/15-login.sh
COPY --from=build /app/dist /usr/share/nginx/html
HEALTHCHECK --interval=10s --timeout=3s --start-period=10s --retries=5 \
    CMD wget -qO- "http://127.0.0.1:${PORT}/healthz" > /dev/null || exit 1
