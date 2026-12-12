# Design

## Context

See proposal.md for why. FastReply was added on 2026-09-27 (V120, spec
`docs/superpowers/specs/2026-09-27-fastreply-channel-design.md`) as a third channel that rides
the WhatsApp burst queue and answers with the Instagram brain. Its footprint:

- **FastReply-only code** (19 backend files): `FastReplyWebhookController`,
  `FastReplyConnectionController`, `FastReplyEventsService`/`UseCase`, `RunFastReplyTurnService`,
  `FastReplyTurnRunner`, `ManageFastReplyConnectionService`/`UseCase`, `FastReplySender`,
  `FastReplyGateway`, `FastReplyHttpGateway`, `FastReplyClientConfig`, `FastReplySignature`,
  `FastReplyConnection` (domain), `FastReplyConnectionRepository` (port) and its JPA entity,
  repository and adapter. Each has tests.
- **Shared code with a FastReply branch:** `RunPendingAiTurnService` (routes FASTREPLY threads to
  `FastReplyTurnRunner`), `SendConversationReplyService` and `ConversationMessenger` (send via
  `FastReplySender`), `SendApiMessageService` (refuses FASTREPLY), `ConversationChannel` and
  `ActivityChannel` (`FASTREPLY` value), `WhatsappJid` (`@fastreply` suffix, `ofFastReply`,
  `isFastReply`, `fastReplyConversationId`), `Conversation` (`startFastReply`, `testThread`),
  `SupervisorLevers` and `SupervisorText`, the owner agent prompt in
  `AnthropicOwnerAdminGateway`, and `application.yml`.
- **`conversations.test_thread`** is set only by FastReply ("Try it" chats). It is read by
  `assistant_activity` (V128 view, four `NOT c.test_thread` filters), `JdbcActivityRepository`,
  `JdbcSupervisorRepository`, `SupervisorLevers`, `ConversationRepositoryAdapter` and returned by
  `ConversationController` to the dashboard.
- **Every table that references `conversations(id)`** does so `ON DELETE CASCADE` (messages,
  payments, pending turns, reminders, pledges, referrals, owner events, owner tasks, sent emails,
  owner threads) or `ON DELETE SET NULL` (web chat sessions, voice orders, action-log target), so
  deleting a conversation removes or detaches everything that hangs off it.
- **Outside the backend:** the router location `/api/webhooks/fastreply/` (proxied to the app),
  the smoke test asserting it answers 404 with `"ok":false`, `FastReplyPanel` on the assistant
  page, channel handling on the conversations page and in `lib/conversation-row.ts`, about 75
  translation lines, and docs-site pages in three languages.

## Goals / Non-Goals

**Goals:**
- No FastReply code path, endpoint, configuration, setting, data or documentation remains.
- The four supported channels and the owner thread behave exactly as before.
- One migration, safe to run on a database with or without FastReply data.

**Non-Goals:**
- Keeping FastReply history or exporting it first (the owner chose deletion).
- Generalising channels (the 2026-09-10 channel audit stays parked).
- Rewriting old Flyway migrations. V120 and V128 stay as written; V129 undoes what is needed.

## Decisions

### 1. Delete data, then structure, in one migration (V129)
```
DELETE FROM conversations WHERE channel = 'FASTREPLY';   -- cascades messages, payments, turns...
DROP TABLE fastreply_connections;
DROP VIEW assistant_activity;
ALTER TABLE conversations DROP COLUMN test_thread;
CREATE VIEW assistant_activity AS ...;                  -- V128 body minus the four test_thread filters
```
The view must be dropped because it depends on `test_thread`. It is recreated from V128's body
with only `AND NOT c.test_thread` removed, so the activity journal is otherwise unchanged. Flyway
runs the migration in one transaction, so a failure leaves the database as it was.

*Alternative:* keep `test_thread` as an always-false column. Rejected because every new query
would still have to remember a filter that means nothing.

### 2. Delete payments made in FastReply conversations instead of detaching them
`payments.conversation_id` is `NOT NULL ... ON DELETE CASCADE`, so they go with their
conversations. Making the column nullable to keep them would change the payment model for a channel
the owner wants gone. A Stripe webhook that arrives later for a deleted payment already logs and
ignores an unknown payment.

### 3. Remove the enum values; there is no fallback reader
`ConversationChannel.FASTREPLY` and `ActivityChannel.FASTREPLY` are removed together with the
migration. After V129 no row can hold `FASTREPLY`, so no tolerant parser is needed. A row
inserted by an old instance after the migration is impossible here: the deploy replaces the single
app instance, and the router stops sending FastReply events in the same release.

### 4. Remove branches, not just dead code
Each `if (channel == FASTREPLY)` and `case FASTREPLY` is removed, leaving the existing path for the
other channels. `ConversationMessenger.canSend` loses its FASTREPLY arm. `RunPendingAiTurnService`
no longer needs `FastReplyTurnRunner`, so its constructor and wiring shrink. Tests that covered the
FastReply branch are deleted with it. Tests of the other channels must still pass unchanged, which
shows their behaviour did not move.

### 5. The router no longer names the path
The `location ^~ /api/webhooks/fastreply/` line is removed, so the path falls through to the web
app, which has no such route and answers 404. The smoke test's FastReply assertion is removed
rather than rewritten. Backend and router ship in the same `deploy-home.sh --build`.

### 6. Correct the in-flight OpenSpec changes in place
`assistant-supervisor` (implemented, not archived), `assistant-first-dashboard` (one task open) and
`account-secrets-one-door` (planned) list FastReply in requirements and design. Their text is
edited to drop it, and no deltas are written against them, because `openspec/specs/` is still
empty. The historical design spec `2026-09-27-fastreply-channel-design.md` gets a "Removed on
<date>, see change remove-fastreply-channel" line at the top and is otherwise kept.

### 7. Docs site
`getting-started/connect-fastreply.md` is deleted in en, es and pt-br, and its sidebar entry is
removed from `astro.config.mjs`. Mentions in the index, glossary, integrations, inbox, customer
memory and REST API pages are removed. The docs build already fails on broken links, which catches
any page still linking to the deleted one. Docs ship with `deploy-docs.sh`.

## Risks / Trade-offs

- [A FastReply conversation turns out to matter after all] → The pre-deploy dump (migration plan
  step 1) keeps it. Restoring a single thread from it is manual.
- [A missed reference to `test_thread` or `FASTREPLY` in hand-written SQL fails only at runtime] →
  The tasks include a repository-wide search for both, and the persistence ITs run the activity
  and supervisor queries against the migrated schema.
- [The recreated view drifts from V128] → It is copied from V128 and `ActivityJournalIT` runs
  against it unchanged.
- [`account-secrets-one-door` is edited while it is waiting to be applied] → Only its FastReply
  mentions change; no task or decision does.

## Migration Plan

1. Dump the database (`ops/backup-db.sh`).
2. Deploy backend, web and router together (`deploy-home.sh --build`). Flyway runs V129 on start;
   the smoke test no longer checks the FastReply path.
3. Check that `POST /api/webhooks/fastreply/x` answers 404, that one WhatsApp and one Instagram
   conversation still get answers, and that the owner thread still reports activity counts.
4. Deploy the docs (`deploy-docs.sh`).
5. **Rollback:** the previous image cannot run on the migrated schema (`test_thread` and the table
   are gone). Rolling back means restoring the dump from step 1 and redeploying the previous tag.
   Roll forward instead where possible.
