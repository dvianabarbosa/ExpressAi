# Tasks

## 1. Stored-credential rule shared by the adapters

- [x] 1.1 Add a `readStored(value)` helper next to `SecretCipher` that decrypts a `v1:` value and returns any other value unchanged (legacy plain text, design decision 2); verify with a unit test covering a ciphertext, a plain `IG…` / `ya29.` / `1//…` value, null and blank
- [x] 1.2 Rewrite the `SecretCipher` Javadoc to say every credential stored to act for a customer uses it, and add the rule to `CLAUDE.md` ("a new stored credential goes through `SecretCipher` in its adapter"); verify by reading both diffs

## 2. Encrypt the Instagram token

- [x] 2.1 `BotRepositoryAdapter` encrypts `instagram_access_token` on write and reads it with `readStored`; verify with a persistence IT that saves a bot with an Instagram token, reads the raw column (starts with `v1:`) and reads the bot back with the original token
- [x] 2.2 Verify a bot row seeded with a plain token still loads with that token (IT), and that `RefreshInstagramTokensService`'s save writes the refreshed token encrypted (IT or existing test extended)

## 3. Encrypt the Google OAuth tokens

- [x] 3.1 `IntegrationRepositoryAdapter.tokensToMap` encrypts `accessToken` and `refreshToken`, and `mapToTokens` reads them with `readStored`; verify with a persistence IT that connects a GOOGLE_CALENDAR integration, checks the raw `config` jsonb has no plain token, and loads it back intact
- [x] 3.2 Verify a seeded plain-token Google integration still loads, and that a token refresh through `GoogleAccessTokens` stores the new access token encrypted (IT or existing test extended)

## 4. Re-encrypt existing rows on start

- [x] 4.1 Add the start-up runner (design decision 3): selects Instagram tokens and Google token values without the `v1:` prefix, writes each encrypted value with a compare-and-set update of only that value, logs `[credential-encrypt] instagram=N google=M skipped=K`; verify with an IT that seeds two plain rows, runs the runner, sees both encrypted and the counts, and runs it again with N=M=0
- [x] 4.2 Verify the compare-and-set: an IT that changes a seeded token between the select and the update sees that row skipped and left as the newer value
- [x] 4.3 Run the backend test suites for core-application, adapter-persistence and adapter-web, and confirm no new failures beyond the two known `SpendRepositoriesIT` ones

## 5. Bound provider bodies in logs

- [x] 5.1 Add `LogText.bounded(String)` (300 characters, then `…(+N)`) with a unit test for short, exact-length, long and null input
- [x] 5.2 Use it in every log statement that prints a provider response body (`body={}` / `response={}` and logged `getResponseBodyAsString()`); verify with `grep -rnE 'body=\{\}|response=\{\}' backend/*/src/main` showing each remaining hit passes through `LogText.bounded`
- [x] 5.3 Read every backend log statement that interpolates a message, reply, transcript, email or token value and fix any that print customer text or a credential; verify by listing the reviewed statements in the PR description
- [x] 5.4 Add the `log-content` rule to `CLAUDE.md` (ids, counts, statuses only; provider bodies through `LogText.bounded`); verify by reading the diff

## 6. One door in the web app

- [x] 6.1 Add a `backendUnavailable()` helper in `lib/backend.ts` returning `503 {"error":"Service unavailable"}`, and use it when `backendIsConfigured()` is false or `backendFetch` throws, in the routes changed below
- [x] 6.2 Remove the Prisma branch from `app/api/bots/route.ts`, `app/api/bots/[id]/route.ts`, `app/api/bots/[id]/integrations/route.ts`, `…/integrations/smtp/route.ts`, `…/integrations/smtp/imap/route.ts`, `app/api/bots/[id]/conversations/route.ts`, `app/api/conversations/[id]/messages/route.ts` and `app/api/google/callback/route.ts`; verify `grep -rnE 'prisma\.(bot|integration|conversation|message)\b' frontend/app frontend/lib` (excluding `lib/generated`) returns nothing
- [x] 6.3 Delete `app/api/webhooks/whatsapp/route.ts` and each module only it imported (`lib/ai`, `lib/google/tokens`, `lib/google/calendar`, `lib/google/gmail`, `lib/transcription`, `lib/guardrails`, then `lib/evolution`), confirming with an import search before each delete that nothing else uses it
- [x] 6.4 Remove the `Bot`, `Integration`, `Conversation` and `Message` models, their enums and `User.bots` from `prisma/schema.prisma` and the matching tables from `prisma/pg/init.sql`, then regenerate the client; verify `npx prisma validate` passes
- [x] 6.5 Verify `npx tsc --noEmit` reports no source errors and `npm run build` passes, and that lint shows no new errors in the changed files
- [x] 6.6 Verify locally against the backend (local full-stack setup): sign in, list assistants, open a conversation, save an email account and start Google connect all work through the proxy; with the backend stopped, the same pages show an error and nothing is written to `expressai_web`

## 7. Production cleanup script

- [x] 7.1 Write `deploy/home/ops/drop-web-assistant-tables.sql`: in one transaction, drop `Message`, `Conversation`, `Integration`, `Bot` and their enums, and fail if any other table depends on them; verify by running it against a local copy of `prisma/pg/init.sql` and listing the remaining tables (`User`, `Account`, `Session`, `VerificationToken`, `AllowedEmail`, `DemoRequest`)
- [x] 7.2 Document the migration plan (design) in `docs/runbooks/home-server.md`: dump first, deploy, check counts and one Instagram and one Google assistant, then run the drop script; verify by reading the section

## 8. Integration check

- [x] 8.1 Run the backend locally on a database seeded with one plain Instagram token and one plain Google integration (no paid calls): the runner logs `instagram=1 google=1`, both values are encrypted afterwards, and the dashboard shows both connections as connected

## Workflow follow-up

- Deploy (migration plan steps 1–3), then the owner runs the drop script (step 4).
- In production, confirm the runner's counts in the app log and that no stored Instagram or Google token lacks the `v1:` prefix.
- Archive the change after that check.
- Next changes: a WhatsApp token per customer; then row-level security and a key per account.
