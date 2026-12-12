#!/usr/bin/env bash
# Installs the ExpressAi backup cron entries into the current user's crontab (idempotent).
# Run on the home server:  ~/apps/expressai/ops/install-cron.sh
set -euo pipefail
DIR="$(cd "$(dirname "$0")/.." && pwd)"
{
  crontab -l 2>/dev/null | grep -v "ops/backup-db.sh" | grep -v "^# ExpressAi: daily logical backup"
  echo "# ExpressAi: daily logical backup of both databases (disk + S3), weekly restore proof. See $DIR/ops/backup-db.sh"
  echo "45 3 * * * cd $DIR && ./ops/backup-db.sh >> $DIR/backup.log 2>&1"
  echo "15 4 * * 0 cd $DIR && ./ops/backup-db.sh --verify >> $DIR/backup.log 2>&1"
} | crontab -
crontab -l | grep -A2 "ExpressAi"
