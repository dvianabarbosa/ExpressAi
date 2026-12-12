#!/usr/bin/env bash
# Initial publication / docs-only improvement over the coupled full-stack deploy:
# build and ship ONLY docs + router; never render/copy secrets or restart app/web/db.
# The remote helper snapshots compose and image refs BEFORE any :home tagging,
# pins each image separately (a global TAG would incorrectly select new app/web
# tags), and automatically rolls back docs/router on failed smoke assertions.
# Usage: ./deploy/home/deploy-docs.sh
# Manual rollback: on the owner host, python3 <printed-release-dir>/deploy-docs-remote.py --rollback <printed-release-dir>
set -euo pipefail
[ "$#" -eq 0 ] || { echo 'usage: deploy-docs.sh (always builds docs + router)' >&2; exit 1; }
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
HOST="${HOME_HOST:?set HOME_HOST to user@host of the server to deploy to}"
SSH_KEY="${HOME_SSH_KEY:-$HOME/.ssh/id_ed25519_home}"
SSH=(ssh -o BatchMode=yes -i "$SSH_KEY" "$HOST")
TAG="docs-$(date -u +%Y-%m-%d-%H%M%S)-$$"
RELEASE="apps/expressai/backups/$TAG"
# Both builds and their content gates finish before any remote mutation.
docker build --platform linux/amd64 -t "expressai-docs:$TAG" "$ROOT/docs-site"
docker build --platform linux/amd64 -t "expressai-router:$TAG" "$ROOT/deploy/router"
"${SSH[@]}" "test -f ~/apps/expressai/docker-compose.yml && mkdir -m 700 ~/$RELEASE"
scp -q -o BatchMode=yes -i "$SSH_KEY" "$ROOT/deploy/home/docker-compose.yml" "$HOST:$RELEASE/candidate.yml"
scp -q -o BatchMode=yes -i "$SSH_KEY" "$ROOT/deploy/home/deploy-docs-remote.py" "$ROOT/deploy/home/smoke-docs.sh" "$HOST:$RELEASE/"
# Loading uniquely tagged images does not move existing image refs.
docker save "expressai-docs:$TAG" "expressai-router:$TAG" | gzip -1 | \
    "${SSH[@]}" "bash -o pipefail -c 'gunzip | docker load'"
"${SSH[@]}" "python3 ~/$RELEASE/deploy-docs-remote.py ~/$RELEASE '$TAG'"
