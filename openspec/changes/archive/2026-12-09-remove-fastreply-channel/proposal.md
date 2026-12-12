# Proposal

## Why

FastReply (fastreply.online), the app whose customers could chat with an assistant as a channel,
no longer exists. Its channel code still runs in every turn, send and dashboard path. It also keeps
a public webhook endpoint open, stores encrypted keys for a dead service, and adds a "test thread"
concept that every activity count, supervisor lever and list query has to skip. The owner has
decided that existing FastReply data is not needed and can be deleted.

## What Changes

- **BREAKING:** remove FastReply as a channel. Nothing receives FastReply events, sends to the
  FastReply Business API, or offers a FastReply settings card. `POST /api/webhooks/fastreply/{botId}`
  is no longer served.
- Delete all FastReply data in one migration: every FastReply conversation, with the messages,
  pending turns, payments and other rows that cascade from it, and every FastReply connection
  (encrypted keys and signing secrets included).
- Remove the FastReply-only "test thread" flag from conversations. The assistant activity view, the
  supervisor's levers and the dashboard stop filtering on it.
- Remove the FastReply channel value from the conversation and activity channel types, and the
  FastReply branches from the shared reply, turn, API-send and messenger code. WhatsApp, Instagram,
  web chat, voice and the dashboard owner thread behave as before.
- Remove FastReply from the dashboard (settings panel, channel labels, translations), the router,
  the deploy smoke test, configuration, `CLAUDE.md`, the customer docs site (three "Connect
  FastReply" pages and mentions in nine others, in en/es/pt-BR) and the assistant's own prompts.
- Remove FastReply mentions from the in-flight OpenSpec changes (`assistant-supervisor`,
  `assistant-first-dashboard`, `account-secrets-one-door`) so archiving them does not put a dead
  channel into the main specs.

## Capabilities

### New Capabilities
- `customer-channels`: which channels an assistant answers customers on, and that a channel that
  is not supported has no endpoint, no settings and no stored data.

### Modified Capabilities
- None. `openspec/specs/` is empty; the in-flight changes that mention FastReply are corrected
  in place before they are archived (see What Changes).

## Impact

- **Backend:** 19 FastReply-only files deleted (webhook and connection controllers, events and turn
  services, sender, gateway, HTTP client and config, signature, connection entity, repository and
  port). FastReply branches removed from `ConversationChannel`, `ActivityChannel`, `WhatsappJid`,
  `Conversation`, `RunPendingAiTurnService`, `SendConversationReplyService`,
  `SendApiMessageService`, `ConversationMessenger`, `ConversationController`,
  `ConversationRepository`, `SupervisorLevers`, `SupervisorText`, the owner agent prompt and the
  activity and supervisor repositories. `fastreply` block removed from `application.yml`.
- **Database:** migration V129 deletes FastReply conversations (cascading), drops
  `fastreply_connections`, and drops `conversations.test_thread` after recreating
  `assistant_activity` without it.
- **Frontend:** `FastReplyPanel.tsx` and `app/api/bots/[id]/fastreply/route.ts` deleted; channel
  handling in the assistant page, conversations page, `lib/conversation-row.ts` and
  `lib/translations.ts`.
- **Deploy:** the router's `/api/webhooks/fastreply/` location and the smoke test's FastReply
  assertion are removed. Backend and router must ship together.
- **Docs:** customer docs site pages and sidebar; the 2026-09-27 FastReply design spec is marked as
  removed, not deleted.
- **Data loss (accepted by the owner):** FastReply conversations, messages and any payments made in
  them are deleted for good.
