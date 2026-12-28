# Self-hosting quickstart

This brings up your own ExpressAi: a PostgreSQL database, the backend and the web app. WhatsApp,
Instagram, Google, Stripe and voice are optional and added afterwards (see the pages linked at the
end).

Self-hosting is supported on a best-effort basis: there is no service-level promise and no paid
support. The hosted service is run by its operator separately; nothing here depends on it.

## What you need

- A Linux, macOS or Windows host with **Docker** and **Docker Compose 2.24 or newer**
  (`docker compose version`). 4 GB of RAM is enough for the three core containers.
- A domain name and a **TLS reverse proxy** (Caddy, nginx, Traefik, a cloud load balancer...) once
  anything outside your machine has to reach the instance. Meta, Stripe and Google only call
  `https` URLs. For a local trial none of this is needed.
- Nothing else to build: the compose file builds the backend (Maven inside Docker) and the web app
  (Node inside Docker).

## 1. Get the code and the settings file

```sh
git clone https://github.com/dvianabarbosa/ExpressAi.git
cd ExpressAi
scripts/init-env.sh
```

The script copies `.env.example` to `.env` and fills in the five required secrets. It never changes
an existing `.env`. To do it by hand, run `cp .env.example .env` and follow the next step.

## 2. Check the required secrets

Five values in `.env` are required. `scripts/init-env.sh` has already generated them; if you copied
the file by hand, generate each one yourself:

```sh
openssl rand -hex 32      # POSTGRES_PASSWORD, EXPRESSAI_BACKEND_INTERNAL_TOKEN, NEXTAUTH_SECRET, IG_RENDER_SECRET
openssl rand -base64 32   # EXPRESSAI_SECRET_KEY
```

Use hex for `POSTGRES_PASSWORD`: it ends up inside a database URL.

`EXPRESSAI_SECRET_KEY` encrypts the secrets the backend stores in the database (per-bot SMTP
passwords). **Back it up.** If you lose it those stored secrets cannot be read
again and owners have to enter them anew.

For a trial on your own machine leave `PUBLIC_APP_URL=http://localhost:3001`. For a real instance
set it to the public address, for example `https://expressai.example.org`, and set
`SESSION_COOKIE_SECURE=true`. The web app bakes `PUBLIC_APP_URL` in when it is built, so after
changing it run `docker compose up -d --build` again.

## 3. Start it

```sh
docker compose up -d --build
```

The first build takes several minutes. When it finishes, `docker compose ps` shows `db`, `app` and
`web` as healthy, and the web app answers on <http://127.0.0.1:3001>. The backend creates the
schema of its own database on first boot; the web app's tables are created from
`frontend/prisma/pg/init.sql` by the database container's first start.

Every published port is bound to `127.0.0.1`. Docker's firewall rules bypass `ufw`, so publishing
on `0.0.0.0` would expose the port to the internet. Reach the instance through your reverse proxy.

## 4. Create the first account

Sign-up is invite-only: an email address can register only if it is in the `AllowedEmail` table of
the web database. Add yours, then sign up at `/auth/signup`:

```sh
docker compose exec db psql -U expressai -d expressai_web \
  -c "INSERT INTO \"AllowedEmail\" (email) VALUES ('you@example.org');"
```

Later accounts need no SQL: an operator (`OPERATOR_EMAILS`) approves them under **Access requests** in the
dashboard.

An email/password account works only after its verification link has been followed. Without an
SMTP server (see below) that email is never sent, so mark the account verified by hand once you
have signed up:

```sh
docker compose exec db psql -U expressai -d expressai_web \
  -c "UPDATE \"User\" SET \"emailVerified\" = now() WHERE email = 'you@example.org';"
```

Then sign in. The first sign-in creates your user in the backend as well.

### Operators

Two comma-separated lists name who may use the operator features (the spend dashboard at
`/dashboard/admin/spend` and the invite list API): `OPERATOR_EMAILS` in `web.env` and
`ADMIN_EMAILS` in `backend.env`. Put the same addresses in both, in lower case: each layer checks
them. Both default to empty, which admits nobody. After adding them run `docker compose up -d`.

An operator can then manage invitations through the web app's `/api/admin/allowed-emails` route
(`GET`, `POST {"email": "...", "note": "..."}` and `DELETE {"email": "..."}`, while signed in), or
keep using the SQL above. Addresses are stored in lower case.

### Talk to an assistant before connecting WhatsApp

With `ANTHROPIC_API_KEY` in `backend.env` (run `docker compose up -d` after adding it), create a bot
and use **Talk to your assistant** on its page. It answers from the bot's own instructions and
knowledge with no channel connected, and carries out no payments, bookings or messages.

## 5. Optional settings

Everything beyond the five secrets goes in plain env files next to `docker-compose.yml`, which
Compose reads if they exist and git ignores:

| File | For | Variable names from |
| --- | --- | --- |
| `backend.env` | the backend | [`backend/.env.example`](../../backend/.env.example) |
| `web.env` | the web app | [`frontend/.env.example`](../../frontend/.env.example) |
| `voice.env` | the voice agent | [`voice/README.md`](../../voice/README.md) |

Copy the lines you need from the example files. [`configuration.md`](configuration.md) explains
what each group does and what switches on when it is filled in.

The settings most instances want first:

- **Email.** `EMAIL_SERVER_HOST`, `EMAIL_SERVER_USER`, `EMAIL_SERVER_PASSWORD` and `EMAIL_FROM` in
  `web.env` (verification and password-reset emails); `MAIL_HOST`, `MAIL_USER`, `MAIL_PASSWORD`,
  `MAIL_FROM` in `backend.env` (platform emails), and `SPEND_ALERTS_TO` for operator alerts.
  Without SMTP the compose file switches off the backend's mail health check so the app can report
  as up.
- **AI.** `ANTHROPIC_API_KEY` (and `OPENAI_API_KEY` for audio transcription and voicemail) in
  `backend.env`.
- **Account plans.** Without billing configured, accounts are unlimited by default (`BUSINESS` plan). To set a cap, set [`EXPRESSAI_DEFAULT_PLAN`](configuration.md#account-plans-and-limits) in `backend.env`.
- **Who you are.** `NEXT_PUBLIC_OPERATOR_NAME`, `NEXT_PUBLIC_CONTACT_EMAIL`,
  `NEXT_PUBLIC_CONTACT_PHONE` and `NEXT_PUBLIC_CONTACT_WHATSAPP` in `.env`. They appear on the
  public pages and in the legal texts, and are baked in at build time (rebuild after changing).

## 6. Optional parts

```sh
docker compose --profile router --profile docs up -d --build
```

| Profile | What it adds |
| --- | --- |
| `router` | An nginx on `127.0.0.1:8090` that sends the public API and the Meta and Stripe webhooks to the backend and everything else to the web app. **Required as soon as Meta, Stripe or Google must reach you**, because the webhook addresses live on the backend. Point your TLS reverse proxy at it instead of at the web app. It sets `X-Forwarded-Proto: https`, so TLS has to end in front of it. |
| `docs` | The documentation site on `127.0.0.1:4321`. |
| `voice` | The voice-call agent. Needs a LiveKit project: see [`voice.md`](voice.md). |

## 7. Connect the channels

None of these is needed to log in and look around. Each page lists the callback and webhook
addresses to register, all of the form `PUBLIC_APP_URL/...`.

- [`meta-app.md`](meta-app.md): WhatsApp and Instagram (the Meta app).
- [`google.md`](google.md): Google sign-in, Calendar and Gmail.
- [`stripe.md`](stripe.md): taking payments for your customers, and billing your own plans.
- [`voice.md`](voice.md): WhatsApp voice calls with an AI agent.

## Updating and backups

See [`operating.md`](operating.md): back up both databases before every update, then
`git pull && docker compose up -d --build`.
