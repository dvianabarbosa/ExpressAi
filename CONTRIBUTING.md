# Contributing to ExpressAi

Thanks for helping. This page covers how to build and test each part, and what a pull request
needs. The architectural rules are in [`CLAUDE.md`](CLAUDE.md); read it before you change the
backend, because several of its rules are enforced in review.

By taking part you agree to follow the [Code of Conduct](CODE_OF_CONDUCT.md). To report a security
problem, do not open an issue; follow [`SECURITY.md`](SECURITY.md).

## Layout

| Directory | What it is | Needs |
|---|---|---|
| `backend/` | Java 21, Spring Boot 3.4, Maven multi-module, Postgres, Flyway | JDK 21, Maven 3.9+, Docker (the persistence tests start Postgres with Testcontainers) |
| `frontend/` | Next.js 16 web app, NextAuth, Prisma | Node 20 or newer, npm |
| `docs-site/` | Astro Starlight documentation site | Node 22 or newer, npm |
| `voice/` | Python LiveKit voice agent | Python 3.13 (what the Docker image uses) or newer |
| `docs/` | User guide, self-hosting guide, dependency license reports | |
| `scripts/` | The publish gate and its git hook | `git`, `python3`, [`gitleaks`](https://github.com/gitleaks/gitleaks) |

Each directory builds on its own. You only need the toolchain of the part you change.

## Backend

There is **no Maven wrapper** in this repository (`./mvnw` does not exist). Use `mvn`.

```bash
cd backend
mvn clean verify                      # compile, unit tests and integration tests for every module
```

To run one module's tests, install the modules it depends on first. `mvn -pl <module> test` reads
the dependencies from your local Maven repository, so it can pass against stale jars that no
longer match the source:

```bash
cd backend
mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external
mvn -pl adapter-web test
```

To run the app, copy `backend/.env.example` to `backend/.env`, fill in the values you need (the
file says which feature each one enables), and start it:

```bash
cd backend
mvn -pl app-bootstrap -am package -DskipTests
java -jar app-bootstrap/target/app-bootstrap-*.jar
```

It needs a Postgres database. Flyway creates the schema on first start. The schema's history
begins at `V1__baseline.sql`; new migrations are `V2__...` and up, and must never edit an
applied one. If you change a database table, add a migration and keep `ddl-auto: validate` passing.

## Web app

```bash
cd frontend
npm ci
npx prisma generate                   # the typed client; run it again after editing prisma/schema.prisma
npm run dev                           # http://localhost:3000
```

Checks to run before you push:

```bash
npx tsc --noEmit
npm run lint
npm run build
npm test
```

`npm test` renders every Instagram post template at its declared field limits in headless Chrome
and fails on overflow. It needs a Chrome or Chromium binary. If it is not found, point to one:

```bash
PUPPETEER_EXECUTABLE_PATH="/path/to/chrome" npm test
```

The template limits live in two places, the Java registry and `frontend/lib/ig-templates/index.mjs`.
Change them together (see `CLAUDE.md`). No continuous-integration job runs this test, so run it
yourself when you touch a template or the web container's base image.

## Documentation site

```bash
cd docs-site
npm ci
npm run dev                           # http://localhost:4321
npm run build                         # also validates every internal link
```

The site is written in English, Spanish and Brazilian Portuguese. If you change a page, change the
other two, or say in the pull request which translations are missing.

## Voice agent

```bash
cd voice
python3 -m venv .venv
.venv/bin/pip install -r requirements-dev.txt
.venv/bin/python -m pytest -q
```

See [`voice/README.md`](voice/README.md) for running the agent against a LiveKit server.

## Spec-driven changes

Larger changes are planned with [OpenSpec](https://github.com/Fission-AI/OpenSpec): a proposal, a
design, specs for the behaviour that changes, and a task list under `openspec/changes/<name>/`.
The accepted behaviour lives in `openspec/specs/`. For a small fix, skip it. For a new feature or
anything that changes behaviour a user could notice, open an issue first so we can agree on the
shape of the change before you write it.

## The publish gate

Every push and pull request runs `scripts/publish-gate.sh`: a credential scan (`gitleaks`) and a
check against a list of private values that must never reach this repository. Install the git hook
so it runs on your machine before you push:

```bash
scripts/install-hooks.sh
```

Run it by hand over what your branch adds, or over the whole tree:

```bash
scripts/publish-gate.sh --diff origin/main...HEAD
scripts/publish-gate.sh --all-files
```

The gate prints file and line only, never the value that matched. If it flags something you
believe is fine, say so in the pull request instead of working around it.

Two rules follow from it:

- Never commit real phone numbers, customer or business names, email addresses, hosts or
  credentials, not even in tests or comments. Test fixtures use invented ones (see the existing
  `600000091` to `600000095` numbers and the "Casa Ejemplo" and "Ana" examples).
- Secrets and per-deployment values come from the environment. Do not add a default that is
  specific to one deployment.

## Pull requests

1. Fork the repository and branch from `main`.
2. Keep the change focused. Add or update the tests that prove it.
3. Run the checks for every part you touched (above).
4. **Sign off every commit** with `git commit -s`. This adds a
   `Signed-off-by: Your Name <you@example.org>` line and certifies the
   [Developer Certificate of Origin](https://developercertificate.org/): you wrote the change, or
   you have the right to submit it under this project's license (AGPL-3.0-only). Pull requests
   with an unsigned commit fail the gate. To fix a branch:
   `git rebase --signoff origin/main`.
5. Describe what changed and why, and how you tested it.

Your contribution is licensed under the [AGPL-3.0-only](LICENSE), like the rest of the project.
The name and logo are reserved; see [`TRADEMARKS.md`](TRADEMARKS.md).
