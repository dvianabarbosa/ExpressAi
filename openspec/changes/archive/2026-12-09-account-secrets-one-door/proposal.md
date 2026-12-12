# Proposal

## Why

Every customer account shares one app and one database. The only thing keeping one account's data
from another's is the ownership checks in the Java API. Three gaps weaken that today:

- Two kinds of channel credential are stored in plain text in the backend database: the Instagram
  access token and the Google Calendar / Gmail OAuth tokens (access and refresh). Only the SMTP /
  IMAP password and webhook secrets are encrypted today.
- The dashboard's web app has a second route to assistant data: its own database, reached through
  Prisma with its own checks. The routes use it only when no backend is configured (local
  development), but the database still holds two old Google connections, which likely contain a
  reusable refresh token in plain text. It also carries a dead WhatsApp webhook route with a whole
  second AI agent behind it.
- Nothing states that customer message text and credentials stay out of the logs.

This change closes those gaps while customers are still few (11 accounts) and the data is small.
It is the first step of account-level isolation for general protection. Postgres row-level
security, a key per account and a WhatsApp token per customer are later changes.

## What Changes

- **Encrypt every channel credential at rest** with the existing `SecretCipher`: the Instagram
  access token and the Google OAuth access and refresh tokens, joining the secrets that are already
  encrypted. Existing rows are encrypted on the first start after deploy. Every reader receives the
  decrypted value from the persistence layer, so the services that use the tokens are unchanged.
- **The dashboard reaches assistant data only through the Java API.** Remove the Prisma fallbacks
  in the Next API routes for assistants, integrations (including SMTP/IMAP), conversations,
  messages and the Google OAuth callback. Remove the Next WhatsApp webhook route, which the router
  never sends traffic to, and the modules only it uses (its own AI agent, Google calendar/Gmail and
  token helpers, transcription, guardrails). **BREAKING (local development only):** the dashboard no
  longer works without a backend configured; production always has one.
- **Clean up the web app's database.** Delete the leftover `Integration` rows (without revoking
  them at Google, see design). Remove the assistant-data models (`Bot`,
  `Integration`, `Conversation`, `Message`) from the web app's schema and drop their tables.
  Accounts, sessions, sign-in and the access allowlist stay there unchanged.
- **Logs never carry customer message text or credentials.** Audit the backend's and web app's log
  statements, fix any that do, and record the rule in `CLAUDE.md`.

Not in this change: row-level security, per-account encryption keys, per-customer WhatsApp tokens,
merging the two user tables. Stored files are already in a private bucket and need nothing here.

## Capabilities

### New Capabilities
- `credential-storage`: where channel and integration credentials are kept and how they are
  protected at rest (encrypted, backend database only, never shown back in full).
- `dashboard-data-path`: the dashboard reads and changes assistant data only through the backend
  API, where account ownership is checked.
- `log-content`: what application logs may contain about customers (ids and counts, never message
  text or credentials).

### Modified Capabilities
- None (no specs exist yet in `openspec/specs/`).

## Impact

- **Backend:** `BotRepositoryAdapter` and `IntegrationRepositoryAdapter` encrypt on write and
  decrypt on read; a one-time re-encryption of existing rows on start; log statements found by the
  audit. No schema change.
- **Frontend:** eight Next API route files lose their Prisma branches;
  `app/api/webhooks/whatsapp/route.ts` and the `lib/` modules only it imports are deleted; `prisma/schema.prisma` loses four
  models; the generated Prisma client is regenerated.
- **Production data:** a one-off cleanup of `expressai_web` (two `Integration` rows, then the four
  tables). Take a backup first, and note that the off-site S3 backup is currently failing.
- **Local development:** running the dashboard now needs the Java backend running too.
- **Ops:** losing `EXPRESSAI_SECRET_KEY` would now also mean every owner reconnecting Instagram and
  Google, as it already does for SMTP passwords. The production key must not be the development
  default.
