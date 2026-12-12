# Operating an ExpressAi instance

## Backups

All state is in the `pgdata` Docker volume: two databases in one PostgreSQL server (`expressai`,
the backend's, and `expressai_web`, the web app's accounts and sessions). Back up **both**, plus
the secrets below:

```sh
mkdir -p backups
docker compose exec -T db pg_dump -U expressai -Fc expressai     > backups/expressai-$(date +%F).dump
docker compose exec -T db pg_dump -U expressai -Fc expressai_web > backups/expressai_web-$(date +%F).dump
```

Restore into an empty database of the same name with `pg_restore --clean --if-exists`, with the
app and web containers stopped (`docker compose stop app web`). Rehearse a restore before you need
one; a backup nobody has restored is a guess.

Also keep, outside the server and in a safe place:

- `.env`, `backend.env`, `web.env` and `voice.env`, especially **`EXPRESSAI_SECRET_KEY`**. The
  encrypted secrets inside the database dump (owners' SMTP passwords and AI keys) are unreadable
  without it.
- Files your owners uploaded, if you configured S3: they live in your bucket, not in the database.

## Updating

```sh
# 1. back up both databases (above)
git pull
docker compose up -d --build     # add the same --profile flags you normally use
docker compose logs -f app       # wait for the "Started" line
```

The backend applies new Flyway migrations on boot. If a boot fails, `docker compose logs app`
names the migration. Restore the backup and go back to the previous revision rather than editing
a migration.

**The web app's schema has no migration tool.** Prisma only generates the client; the tables are
created from [`frontend/prisma/pg/init.sql`](../../frontend/prisma/pg/init.sql) when the database
is first created. When a change touches `frontend/prisma/schema.prisma`, `init.sql` is regenerated
to match, but an existing database is not altered. Work out the difference
(`git diff` on `init.sql` between your old and new revision) and apply it by hand to
`expressai_web`, in a transaction, after a backup.

## Changing the public URL

`PUBLIC_APP_URL` is baked into the web bundle, and OAuth redirect URIs and webhook addresses at
Meta, Google and Stripe all contain it. Changing it means: edit `.env`, rebuild
(`docker compose up -d --build`), then update every address on the provider side, or sign-ins and
webhooks stop working.

## Health

- `docker compose ps` shows `db`, `app` and `web` healthy.
- The backend's own check is `http://app:8080/actuator/health` inside the compose network.
- With the `router` or `docs` profile, `/healthz` on those containers answers 200.
- `GET /api/instance/features` shows which integrations the instance has configured.

## Database migrations

The schema is managed by Flyway. Migrations live in
`backend/adapter-persistence/src/main/resources/db/migration/` and are applied when the backend
boots. `V1__baseline.sql` is the schema as of the first public release. New migrations start at
`V2`.

Never edit a migration that has been released: Flyway checks checksums on every boot and refuses to
start when one changed.

### Squashing migrations

When the migration folder has grown long, it can be squashed into a new baseline. Prove the
squash is equivalent before shipping it:

1. Build database A by migrating an empty PostgreSQL 16 database through the existing
   migrations.
2. Dump A with `pg_dump --schema-only --no-owner --no-privileges --no-comments`. Remove the `SET`
   lines, the `\restrict` and `\unrestrict` meta-commands (Flyway's JDBC runner cannot execute
   them) and the `flyway_schema_history` table. Save the result as the new baseline. Add any
   reference rows a fresh install needs. Backfills that only touch existing customer rows do not
   belong in it.
3. Build database B by migrating an empty PostgreSQL 16 database with only the baseline.
4. Compare the two:

   ```sh
   scripts/compare-databases.sh postgresql://USER:PASSWORD@HOST:PORT/A postgresql://USER:PASSWORD@HOST:PORT/B
   ```

   The script diffs the schema-only and the data-only dumps, ignores `flyway_schema_history`, and
   exits non-zero on any difference. It needs `pg_dump`, `perl` and `diff`. Use the same `pg_dump`
   major version for both databases.
5. Boot the backend on an empty database with `spring.jpa.hibernate.ddl-auto: validate` and check
   that Flyway reports exactly one applied migration, then run the full backend suite
   (`mvn -q -DskipTests install` on the modules, then `mvn verify`).

An existing deployment keeps its schema. To mark the baseline as applied there without running
it, back up the database, stop the backend, drop `flyway_schema_history` (Flyway refuses to
baseline while the table exists, even empty), then run `flyway baseline -baselineVersion=1`
against it. Do this before the backend starts: it does not baseline on its own.
