#!/bin/sh
# Runs once, on the first start of an empty Postgres data directory. The image entrypoint has already
# created $POSTGRES_DB (the backend's database; Flyway fills it). This adds the web app's database
# and loads its schema, which Prisma does not migrate by itself.
set -eu
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d postgres -c "CREATE DATABASE expressai_web OWNER $POSTGRES_USER;"
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d expressai_web -f /web-schema.sql
