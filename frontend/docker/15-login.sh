#!/bin/sh
# Turns on the login page for the whole site (pages and /api) when FRONTEND_USER and FRONTEND_PASSWORD
# are set; without them the site is open (local use). The backend checks the password and the session,
# so it needs the same two variables.
set -eu
if [ -n "${FRONTEND_USER:-}" ] && [ -n "${FRONTEND_PASSWORD:-}" ]; then
    printf 'auth_request /_session;\nerror_page 401 = @login;\n' > /etc/nginx/login.conf
    echo "15-login: login page on for user $FRONTEND_USER"
else
    : > /etc/nginx/login.conf
    echo "15-login: no FRONTEND_USER/FRONTEND_PASSWORD, site is open"
fi
