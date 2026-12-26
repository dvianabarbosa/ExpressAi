#!/bin/sh
# Renders nginx.conf from the template, then waits for the upstream hostname to
# resolve before starting nginx.
#
# The wait is load-bearing: nginx resolves proxy_pass/upstream hostnames at
# config-load time and exits if one does not resolve. Without this, the router
# would crash-loop whenever it happened to start before the service DNS was
# ready, and the deployment health check would go red for a reason that has
# nothing to do with the apps.
set -eu

UPSTREAM_HOST="${UPSTREAM_HOST:-localhost}"
# Per-upstream overrides for stacks whose siblings are separate hosts (the home
# compose stack sets WEB_HOST=web APP_HOST=app). Lightsail leaves both unset.
WEB_HOST="${WEB_HOST:-$UPSTREAM_HOST}"
APP_HOST="${APP_HOST:-$UPSTREAM_HOST}"
RESOLVE_TIMEOUT="${RESOLVE_TIMEOUT:-60}"

export WEB_HOST APP_HOST
envsubst '${WEB_HOST} ${APP_HOST}' \
    < /etc/nginx/nginx.conf.template \
    > /etc/nginx/nginx.conf

# Docs must never join the blocking app/web DNS wait. Its isolated vhost resolves
# on requests so missing/recreated docs containers cannot stop the shared router.
mkdir -p /etc/nginx/docs-enabled
rm -f /etc/nginx/docs-enabled/docs.conf
if [ -n "${DOCS_HOST:-}" ]; then
    case "$DOCS_HOST" in
        *[!a-zA-Z0-9._-]*|-*|.*) echo "router: invalid DOCS_HOST" >&2; exit 1 ;;
    esac
    DOCS_PORT="${DOCS_PORT:-80}"
    case "$DOCS_PORT" in
        ''|*[!0-9]*) echo "router: invalid DOCS_PORT" >&2; exit 1 ;;
    esac
    export DOCS_HOST DOCS_PORT
    envsubst '${DOCS_HOST} ${DOCS_PORT}' < /etc/nginx/docs.conf.template > /etc/nginx/docs-enabled/docs.conf
fi

echo "router: upstreams web=${WEB_HOST} app=${APP_HOST}"

for host in "$WEB_HOST" "$APP_HOST"; do
    i=0
    while [ "$i" -lt "$RESOLVE_TIMEOUT" ]; do
        if getent hosts "$host" >/dev/null 2>&1; then
            echo "router: ${host} resolved after ${i}s"
            break
        fi
        i=$((i + 1))
        sleep 1
    done
    if ! getent hosts "$host" >/dev/null 2>&1; then
        echo "router: ${host} did not resolve within ${RESOLVE_TIMEOUT}s" >&2
        exit 1
    fi
done

nginx -t
exec nginx -g 'daemon off;'
