#!/usr/bin/env bash
# Ships the ExpressAi stack to the HOME server and starts it there.
#
#   ./deploy/home/deploy-home.sh              # ship the locally built images + config, up -d
#   ./deploy/home/deploy-home.sh --build      # build jar + 4 images first (WITH_CHROMIUM=1), then ship
#   ./deploy/home/deploy-home.sh --config     # only re-render + copy env/compose, restart what changed
#
# Images travel as `docker save | ssh docker load` — no registry. Each ship tags the
# four images with a date tag and points :home at it; roll back with
#   ssh home 'cd ~/apps/expressai && TAG=<date-tag> docker compose up -d'
#
# Secrets are rendered from ~/.expressai-lightsail by render-env.py and copied with
# mode 600; nothing is printed. See docs/self-hosting/operating.md.
set -euo pipefail

HOST="${HOME_HOST:?set HOME_HOST to user@host of the server to deploy to}"
SSH_KEY="${HOME_SSH_KEY:-$HOME/.ssh/id_ed25519_home}"
REMOTE_DIR="apps/expressai"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
MODE="${1:-ship}"
case "$MODE" in ship|--build|--config) ;; *) echo 'usage: deploy-home.sh [--build|--config]' >&2; exit 1 ;; esac
[ "$#" -le 1 ] || { echo 'expected at most one option' >&2; exit 1; }

SSH=(ssh -o BatchMode=yes -i "$SSH_KEY" "$HOST")
run() { "${SSH[@]}" "$@"; }

if [ "$MODE" = "--build" ]; then
    echo "==> Building backend jar..."
    (cd "$ROOT/backend" && mvn -pl app-bootstrap -am -DskipTests=true clean package -q)
    echo "==> Building images (amd64, Chromium in)..."
    docker build -q --platform linux/amd64 -t expressai-app:latest "$ROOT/backend" >/dev/null
    docker build -q --platform linux/amd64 -t expressai-router:latest "$ROOT/deploy/router" >/dev/null
    # Operator identity and analytics are baked into the web bundle at build time, so they come
    # from the build caller's environment (unset or empty: the image carries none of them).
    web_args=()
    for v in NEXT_PUBLIC_ANALYTICS_IDS NEXT_PUBLIC_CONTACT_WHATSAPP NEXT_PUBLIC_OPERATOR_NAME \
             NEXT_PUBLIC_CONTACT_EMAIL NEXT_PUBLIC_CONTACT_PHONE NEXT_PUBLIC_SOURCE_URL; do
        [ -z "${!v:-}" ] || web_args+=(--build-arg "$v=${!v}")
    done
    docker build -q --platform linux/amd64 --build-arg NEXT_PUBLIC_FACEBOOK_LOGIN=true \
        --build-arg WITH_CHROMIUM=1 ${web_args[@]+"${web_args[@]}"} -t expressai-web:latest "$ROOT/frontend" >/dev/null
    docker build -q --platform linux/amd64 -t expressai-docs:latest "$ROOT/docs-site" >/dev/null
fi

# Fail before touching remote compose or secrets, including the initial docs release.
if [ "$MODE" = --config ]; then
    run 'for i in app web router docs; do docker image inspect expressai-$i:home >/dev/null || exit 1; done'
else
    for img in app web router docs; do
        docker image inspect "expressai-$img:latest" >/dev/null 2>&1 || { echo "missing local image expressai-$img:latest; run with --build" >&2; exit 1; }
    done
fi

echo "==> Rendering env files..."
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
python3 "$ROOT/deploy/home/render-env.py" "$WORK/secrets"

echo "==> Syncing compose + scripts + secrets to $HOST:~/$REMOTE_DIR ..."
run "mkdir -p ~/$REMOTE_DIR/secrets ~/$REMOTE_DIR/init-db ~/$REMOTE_DIR/ops ~/$REMOTE_DIR/backups && chmod 700 ~/$REMOTE_DIR/secrets ~/$REMOTE_DIR/backups"
# Snapshot BEFORE moving :home. A pre-docs rollback needs this compose as well as
# the actual running image IDs, not a date tag that never contained a docs image.
TAG="$(date -u +%Y-%m-%d-%H%M%S)-$$"
run "cd ~/$REMOTE_DIR && mkdir -m 700 backups/release-$TAG && \
    if [ -f docker-compose.yml ]; then cp -p docker-compose.yml backups/release-$TAG/; fi && \
    docker ps -aq --filter label=com.docker.compose.project=expressai | \
    xargs -r docker inspect --format '{{index .Config.Labels \"com.docker.compose.service\"}} {{.Config.Image}} {{.Image}}' > backups/release-$TAG/image-refs.txt"
scp -q -i "$SSH_KEY" "$ROOT/deploy/home/init-db/"* "$HOST:$REMOTE_DIR/init-db/"
scp -q -i "$SSH_KEY" "$ROOT/deploy/home/ops/"* "$HOST:$REMOTE_DIR/ops/"
scp -q -i "$SSH_KEY" "$WORK/secrets/"*.env "$HOST:$REMOTE_DIR/secrets/"
run "chmod 600 ~/$REMOTE_DIR/secrets/*.env && chmod +x ~/$REMOTE_DIR/ops/*.sh ~/$REMOTE_DIR/init-db/*.sh"

if [ "$MODE" != "--config" ]; then
    echo "==> Shipping images as tag $TAG (this is the slow step; web is ~1.5 GB)..."
    for img in app web router docs; do
        docker tag "expressai-$img:latest" "expressai-$img:$TAG"
    done
    docker save expressai-app:"$TAG" expressai-web:"$TAG" expressai-router:"$TAG" expressai-docs:"$TAG" | gzip -1 | run "bash -o pipefail -c 'gunzip | docker load'" | sed 's/^/    /'
    run "for i in app web router docs; do docker tag expressai-\$i:$TAG expressai-\$i:home || exit 1; done"
    echo "    remote :home now -> $TAG"
fi

run 'for i in app web router docs; do docker image inspect expressai-$i:home >/dev/null || exit 1; done'
scp -q -i "$SSH_KEY" "$ROOT/deploy/home/docker-compose.yml" "$HOST:$REMOTE_DIR/docker-compose.yml"

echo "==> docker compose up -d ..."
# HOME_UP_SERVICES=db limits the first start to the database so the restore can run
# before the apps ever see an empty schema.
run "cd ~/$REMOTE_DIR && TAG=home docker compose up -d --remove-orphans ${HOME_UP_SERVICES:-}"
if [ -n "${HOME_UP_SERVICES:-}" ]; then echo "    started only: $HOME_UP_SERVICES — skipping health wait and smoke test"; exit 0; fi

echo "==> Waiting for app health (Flyway + Spring boot, up to 4 min)..."
for _ in $(seq 1 48); do
    STATE=$(run "docker inspect --format '{{.State.Health.Status}}' expressai-app-1 2>/dev/null || echo missing")
    [ "$STATE" = healthy ] && { echo "    app healthy"; break; }
    sleep 5
done
[ "$STATE" = healthy ] || { echo "    app is $STATE — check: ssh home 'cd ~/apps/expressai && docker compose logs --tail 100 app'" >&2; exit 1; }

echo "==> Smoke assertions on the router (loopback)"
run 'bash -s' < "$ROOT/deploy/home/smoke-docs.sh"
echo "Public check (after DNS + Caddy): curl -s https://app.expressai.bot/healthz"
