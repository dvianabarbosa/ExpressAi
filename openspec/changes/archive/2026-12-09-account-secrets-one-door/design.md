# Design

## Context

See proposal.md for the motivation. The current state that shapes the approach:

- **Encryption already exists.** `SecretCipher` (AES-256-GCM, `AesGcmSecretCipher`) writes
  `v1:` + base64(IV ‖ ciphertext ‖ tag). Persistence adapters call it directly:
  `IntegrationRepositoryAdapter` for the SMTP/IMAP password, `WebhookEndpointRepositoryAdapter`
  for signing secrets. The key is
  `expressai.security.secret-key` (`EXPRESSAI_SECRET_KEY`). Production's key is set and is not the
  all-zero development default (checked 2026-12-08 without printing it).
- **Two plain-text credentials.** `bots.instagram_access_token` (text column, written by
  `BotRepositoryAdapter`) and the Google OAuth tokens inside `integrations.config` (jsonb keys
  `accessToken`, `refreshToken`, written by `IntegrationRepositoryAdapter.tokensToMap`). The
  `SecretCipher` Javadoc says "OAuth tokens don't use this", which is why Google tokens were left
  out. Every reader goes through these two adapters, so services never see the stored form.
- **The web app's second door.** Eight Next API routes start with
  `if (backendIsConfigured()) { proxy }` and otherwise read or write the `expressai_web` database
  through Prisma. Production always sets `EXPRESSAI_BACKEND_URL`, so in production only the proxy
  branch runs. `app/api/webhooks/whatsapp/route.ts` is the Evolution-era pipeline: the router sends
  `/api/webhooks/whatsapp` to the Java app, so nothing reaches it. It alone imports `lib/ai`,
  `lib/google/{tokens,calendar,gmail}`, `lib/transcription` and `lib/guardrails`, and it is the
  only code that logs message text in the web app.
- **`expressai_web` holds** `User`, `Account`, `Session`, `VerificationToken`, `AllowedEmail`,
  `DemoRequest` (still used by sign-in) and `Bot`, `Integration`, `Conversation`, `Message` (not
  used in production). `Integration` has one GMAIL and one GOOGLE_CALENDAR row. The schema is
  managed by `frontend/prisma/schema.prisma` and `frontend/prisma/pg/init.sql`; there are no Prisma
  migrations.
- **Logs.** No backend log line was found printing customer text. Nine files log a provider's
  response body unbounded (`body={}` / `response={}`), and 22 places read
  `getResponseBodyAsString()`.

## Goals / Non-Goals

**Goals:**
- No owner reconnects anything; Instagram and Google keep working through the upgrade.
- Encryption stays in the persistence adapters, the one pattern the codebase already uses.
- The web app has no code path that touches assistant data except the proxy.

**Non-Goals:**
- Rotating `EXPRESSAI_SECRET_KEY`, or a key per account (later change).
- Refusing to start on the development key (production was checked by hand; a guard needs a
  reliable "this is production" signal the app does not have yet).
- Moving sign-in out of `expressai_web` or merging the two user tables.
- Encrypting email verification tokens (`verification_tokens`), which are short-lived and
  single-use.

## Decisions

### 1. Encrypt in the persistence adapters, not with a JPA converter
`BotRepositoryAdapter` encrypts on write and decrypts on read for `instagram_access_token`;
`IntegrationRepositoryAdapter` does the same for the `accessToken` and `refreshToken` map values.
The domain and services keep plain values.

*Alternative:* a JPA `AttributeConverter`. It would fit the Instagram column but not values
inside a jsonb map, and it would be a second pattern next to the adapter-level one used for SMTP
and webhooks.

### 2. Reads accept the old plain form
A stored value that does not start with `v1:` is read as legacy plain text. No real token
collides: Instagram tokens start `IG`, Google access tokens `ya29.`, refresh tokens `1//`. This
keeps every row readable between deploy and re-encryption, and makes the re-encryption safe to
re-run. A small helper next to the cipher (`readStored(value)`) holds the rule so both adapters
share it. The rule stays after the change: it costs nothing, and it keeps a restored old backup
readable.

### 3. Existing rows are re-encrypted by a start-up job with compare-and-set updates
A runner on `ApplicationReadyEvent` (the `BotDocumentBackfillRunner` pattern) selects rows whose
Instagram token or Google tokens do not start with `v1:`, encrypts them, and writes **only that
value** with a conditional update (`... where id = ? and <column/value> = <old plain value>`).
It logs counts only (`[credential-encrypt] instagram=N google=M skipped=K`).

- Targeted updates instead of loading and saving the `Bot` aggregate: a full save could overwrite
  a concurrent change, which is a known race in this codebase.
- The compare-and-set skips a row that the token-refresh jobs changed in the meantime; that row
  is already encrypted because the adapter wrote it.

*Alternatives:* a Flyway Java migration (runs before Spring has the key and blocks boot on
failure), or SQL with `pgcrypto` (puts the key into SQL and needs a second ciphertext format).

### 4. Fix the cipher's documentation
The `SecretCipher` Javadoc changes from "OAuth tokens don't use this" to "every credential stored
to act for a customer uses this". `CLAUDE.md` gets the rule: a new stored credential goes through
`SecretCipher` in its adapter.

### 5. The web app always proxies; no backend means 503
Each of the eight routes loses its Prisma branch. When `backendIsConfigured()` is false the
route answers `503 {"error":"Service unavailable"}` through one helper in `lib/backend.ts`, and a
`backendFetch` that throws (backend unreachable) is caught the same way. The dashboard already
shows request errors, so no UI change is needed.

### 6. Delete the dead webhook pipeline whole
`app/api/webhooks/whatsapp/route.ts` and the modules only it imports are deleted. Before deleting
each module, an import search confirms nothing else uses it; `lib/evolution` becomes unused once
the `bots` routes lose their fallbacks and goes too. `tsc` and `next build` prove nothing else
referenced them.

### 7. Remove the four tables in two steps, after the code
1. Ship the web app without the models (schema, `init.sql`, generated client). Nothing reads the
   tables any more.
2. Then drop them with a one-off script, `deploy/home/ops/drop-web-assistant-tables.sql`
   (`Message`, `Conversation`, `Integration`, `Bot`, then their enums), run by the owner after a
   fresh dump of `expressai_web`. `User.bots` goes from the Prisma schema with the `Bot` model.

Dropping after the deploy means a rollback of the web image still finds its tables.

### 8. Delete the old Google rows without revoking them
The two `Integration` rows are dropped with their table and are not revoked at Google first.
Revoking a token revokes the whole grant for that Google account and OAuth client, so if the same
owner reconnected through the backend with the same client, revoking would also cut off the live
connection. The rows date from before the backend owned Google sign-in, and Google expires a
refresh token that has gone unused for six months, so they are most likely dead already.

### 9. Logs: one bounding helper and a written rule
A `LogText.bounded(String)` helper (300 characters, then `…(+N)`) is used wherever a provider
response body is logged. The rule from the `log-content` spec goes into `CLAUDE.md`. The web
app's only text-logging code is deleted with the webhook pipeline (decision 6).

## Risks / Trade-offs

- [Rolling back the backend after the re-encryption leaves the old version reading `v1:…` as a
  token, so Instagram and Google calls fail] → Roll forward instead. If a rollback is unavoidable,
  owners reconnect Instagram and Google. The pre-deploy dump also holds the plain values.
- [Losing `EXPRESSAI_SECRET_KEY` now also loses Instagram and Google connections] → It already
  loses SMTP passwords. The key lives in `~/.expressai-lightsail/backend.env`,
  and the runbook says so.
- [A missed reader that reads the column without the adapter] → All Instagram and Google token
  readers were traced to the two adapters. The re-encryption logs counts, and a test reads an
  encrypted token back through each adapter.
- [Local development without the backend stops working] → The documented local setup already
  runs the backend jar.
- [Backups still hold the old plain tokens] → On-server dumps rotate out after 14 days. Older S3
  copies keep them until deleted. That is accepted; the S3 key is broken today anyway.

## Migration Plan

1. Take a database dump of both databases (`ops/backup-db.sh`) and keep it outside the rotation.
2. Deploy backend and web together (`deploy-home.sh --build`). On start the runner logs its
   counts. Check that one Instagram assistant still answers a DM and one Google assistant still
   reads its calendar.
3. Confirm with a direct read that no Instagram or Google token value lacks the `v1:` prefix.
4. The owner runs `deploy/home/ops/drop-web-assistant-tables.sql` against `expressai_web`.
5. **Rollback:** before step 4, redeploy the previous tag (see Risks for Instagram/Google). After
   step 4, the web image of the previous tag cannot run its dead fallbacks anyway, because
   production always has a backend.
