#!/usr/bin/env bash
# Run on the home host (or with a local test URL); no credentials are required.
# Tests real pages, not just the router's synthetic health response.
set -euo pipefail
BASE="${1:-http://127.0.0.1:8090}"
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
check() {
    local host=$1 path=$2 expected=$3 pattern=${4:-} status
    status=$(curl -sS --max-time 30 -o "$WORK/body" -D "$WORK/headers" \
        -w '%{http_code}' -H "Host: $host" -H 'X-Forwarded-Proto: https' "$BASE$path")
    [ "$status" = "$expected" ] || { echo "$host $path: expected $expected, got $status" >&2; return 1; }
    if [ -n "$pattern" ]; then
        grep -Eq "$pattern" "$WORK/body" || { echo "$host $path: expected page content missing" >&2; return 1; }
    fi
    printf '%s %s %s\n' "$host" "$path" "$status"
}
check app.expressai.bot /healthz 200
check app.expressai.bot /auth/signin 200
check app.expressai.bot /api/webhooks/whatsapp 403
check www.expressai.bot / 200
check docs.expressai.bot / 200 '<title>[^<]*ExpressAi'
check docs.expressai.bot /healthz 200
check docs.expressai.bot /es/settings/contacts/ 200 '<title>[^<]*Contactos'
check docs.expressai.bot /pt-br/settings/contacts/ 200 '<title>[^<]*Contatos'
check docs.expressai.bot /__docs_smoke_missing_page__/ 404
check docs.expressai.bot '/settings/contacts?docs-smoke=1' 301
# A relative redirect or the public HTTPS origin is safe behind Caddy; an internal
# hostname, http origin, missing query string or changed path is not.
tr -d '\r' < "$WORK/headers" | grep -Eiq '^location: (https://docs\.expressai\.bot)?/settings/contacts/\?docs-smoke=1$' || {
    echo 'docs redirect lost its public origin, path or query string' >&2; exit 1;
}
