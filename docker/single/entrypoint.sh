#!/bin/bash
# Single image: starts the backend on 127.0.0.1:BACKEND_PORT and nginx on PORT in front of it.
# The first of the two to exit stops the container, so the platform restarts both.
set -euo pipefail

# Started as root (e.g. Railway with RAILWAY_RUN_UID=0, whose volumes are owned by root): hand /data
# to the app user and run everything as that user, as when the image starts normally
if [ "$(id -u)" = 0 ]; then
    chown -R app:app "${AGENT_DATA_DIR:-/data}"
    exec setpriv --reuid=app --regid=app --init-groups "$0" "$@"
fi

work=/tmp/nginx
mkdir -p "$work"

# The playground's proxy key: generated in memory at each start (nothing in /data), added to AGENT_API_KEYS and
# marked as the playground's with AGENT_PLAYGROUND_KEY, so the screen's runs go to Channels > Playground
if [ -n "${AGENT_API_KEY:-}" ]; then
    echo "entrypoint: WARNING AGENT_API_KEY is no longer read and was ignored; the playground uses a generated key" >&2
    unset AGENT_API_KEY
fi
AGENT_PLAYGROUND_KEY=$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')
AGENT_API_KEYS="${AGENT_API_KEYS:+$AGENT_API_KEYS,}$AGENT_PLAYGROUND_KEY"
export AGENT_PLAYGROUND_KEY AGENT_API_KEYS

# Login page on the playground (pages and /api) when FRONTEND_USER and FRONTEND_PASSWORD are set;
# the backend, in this same container, reads them too and checks the password and the session
if [ -n "${FRONTEND_USER:-}" ] && [ -n "${FRONTEND_PASSWORD:-}" ]; then
    printf 'auth_request /_session;\nerror_page 401 = @login;\n' > "$work/login.conf"
    echo "entrypoint: login page on for user $FRONTEND_USER"
else
    : > "$work/login.conf"
    echo "entrypoint: WARNING no FRONTEND_USER/FRONTEND_PASSWORD, the playground is open to anyone who can reach it"
fi
export PORT BACKEND_PORT

envsubst '${PORT} ${BACKEND_PORT} ${AGENT_PLAYGROUND_KEY}' \
    < /etc/agent-server/nginx.conf.template > "$work/nginx.conf"

# The backend only listens inside the container; PORT belongs to nginx
# shellcheck disable=SC2086
PORT="$BACKEND_PORT" SERVER_ADDRESS=127.0.0.1 java $JAVA_OPTS -jar /app/app.jar &
java_pid=$!
nginx -e stderr -c "$work/nginx.conf" -g 'daemon off;' &
nginx_pid=$!

trap 'kill -TERM "$java_pid" "$nginx_pid" 2>/dev/null || true' TERM INT
status=0
wait -n || status=$?
kill -TERM "$java_pid" "$nginx_pid" 2>/dev/null || true
wait || true
exit "$status"
