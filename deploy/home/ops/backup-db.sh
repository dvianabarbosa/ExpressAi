#!/usr/bin/env bash
# Daily logical backup of both ExpressAi databases. Runs from the server user's crontab on the
# home server; no root.
#
#   ./ops/backup-db.sh           # pg_dump -Fc both dbs -> backups/<stamp>/, prune, upload to S3
#   ./ops/backup-db.sh --verify  # restore the newest expressai dump into a scratch db and count tables
#
# Offsite copy: the existing ExpressAi S3 bucket (S3_BUCKET_NAME in secrets/backend.env)
# under backups/postgres/, using the backend's own AWS keys — they already write to that
# bucket for media. 14 daily copies are kept on disk; S3 keeps everything (set a lifecycle
# rule on the prefix if that ever matters).
set -euo pipefail
cd "$(dirname "$0")/.."
RETAIN_DAYS=14
DBS="expressai expressai_web"

log() { echo "[$(date '+%F %T')] $*"; logger -t expressai-backup "$*" || true; }

# shellcheck disable=SC1091
set -a; source secrets/db.env; set +a
BACKEND_ENV=secrets/backend.env
getvar() { grep -E "^$1=" "$BACKEND_ENV" | head -1 | cut -d= -f2- | sed -e 's/^"//' -e 's/"$//' -e 's/\$\$/$/g' -e 's/\\"/"/g' -e 's/\\\\/\\/g'; }

if [ "${1:-}" = "--verify" ]; then
    NEWEST=$(ls -1d backups/2*/ 2>/dev/null | sort | tail -1)
    [ -n "$NEWEST" ] || { log "no backups to verify"; exit 1; }
    log "verifying $NEWEST/expressai.dump into scratch db"
    docker compose exec -T db psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d postgres -c "DROP DATABASE IF EXISTS backup_verify;" -c "CREATE DATABASE backup_verify;" >/dev/null
    docker compose exec -T db pg_restore -U "$POSTGRES_USER" -d backup_verify --no-owner --no-privileges < "$NEWEST/expressai.dump"
    N=$(docker compose exec -T db psql -U "$POSTGRES_USER" -d backup_verify -Atc "select count(*) from information_schema.tables where table_schema='public'")
    docker compose exec -T db psql -U "$POSTGRES_USER" -d postgres -c "DROP DATABASE backup_verify;" >/dev/null
    [ "$N" -gt 30 ] || { log "VERIFY FAILED: only $N tables restored"; exit 1; }
    log "verify OK: $N tables restored from $NEWEST"
    exit 0
fi

STAMP=$(date +%Y%m%d-%H%M%S)
OUT="backups/$STAMP"; mkdir -p "$OUT"
for db in $DBS; do
    docker compose exec -T db pg_dump -U "$POSTGRES_USER" -d "$db" -Fc --no-owner --no-privileges > "$OUT/$db.dump"
    SIZE=$(stat -c %s "$OUT/$db.dump")
    [ "$SIZE" -gt 2048 ] || { log "FAILED: $db.dump is only $SIZE bytes"; exit 1; }
done
log "dumped $DBS into $OUT ($(du -sh "$OUT" | cut -f1))"

# prune local copies (never the lightsail-* migration dumps)
find backups -maxdepth 1 -type d -name '2*' -mtime +"$RETAIN_DAYS" -exec rm -rf {} + 2>/dev/null || true

BUCKET=$(getvar S3_BUCKET_NAME); REGION=$(getvar AWS_REGION)
if [ -n "$BUCKET" ]; then
    AWS_ACCESS_KEY_ID=$(getvar AWS_ACCESS_KEY_ID) AWS_SECRET_ACCESS_KEY=$(getvar AWS_SECRET_ACCESS_KEY) AWS_DEFAULT_REGION="${REGION:-eu-west-1}" \
        aws s3 cp --only-show-errors --recursive "$OUT" "s3://$BUCKET/backups/postgres/$STAMP/" \
        && log "uploaded to s3://$BUCKET/backups/postgres/$STAMP/" \
        || log "WARNING: S3 upload failed (local copy kept)"
else
    log "WARNING: S3_BUCKET_NAME not set; local copy only"
fi
