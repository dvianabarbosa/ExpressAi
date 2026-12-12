#!/bin/sh
# Runs once, on first start of an empty data directory. The entrypoint has already
# created $POSTGRES_DB (expressai); this adds the dashboard's Prisma database so
# both exist before the restore, exactly as on the Lightsail instance.
set -eu
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d postgres -c "CREATE DATABASE expressai_web OWNER $POSTGRES_USER;"
