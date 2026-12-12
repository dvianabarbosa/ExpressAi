# Tasks

## 1. Migration

- [x] 1.1 Write `V129__remove_fastreply.sql` (design decision 1): delete FASTREPLY conversations, drop `fastreply_connections`, drop `assistant_activity`, drop `conversations.test_thread`, recreate `assistant_activity` from V128's body with only the four `AND NOT c.test_thread` filters removed; verify with a persistence IT that seeds a FASTREPLY conversation with a message, a payment and a pending turn plus a WhatsApp conversation, runs the migrations, and finds only the WhatsApp rows left
- [x] 1.2 Verify `ActivityJournalIT`, `SupervisorRepositoryIT` and `SupervisorStateIT` pass against the migrated schema after their test-thread cases are removed (test threads no longer exist)

## 2. Backend: delete the FastReply-only code

- [x] 2.1 Delete the 19 FastReply-only main files listed in design Context and their tests; verify `grep -rliE 'fastreply' backend/*/src` lists only files handled in group 3
- [x] 2.2 Remove the `expressai.fastreply` block from `application.yml` and the "FastReply" wording in the customer-chat model comment; verify the app context starts in the `app-bootstrap` test

## 3. Backend: remove the FastReply branches from shared code

- [x] 3.1 Remove `FASTREPLY` from `ConversationChannel` and `ActivityChannel`, and the `@fastreply` suffix, `ofFastReply`, `isFastReply` and `fastReplyConversationId` from `WhatsappJid`; verify the core-domain tests pass after deleting the FastReply cases
- [x] 3.2 Remove `Conversation.startFastReply` and the `testThread` field, accessor and persistence mapping (`ConversationJpaEntity`, `ConversationRepositoryAdapter`, `ConversationRepository`); verify the core-domain and adapter-persistence tests pass
- [x] 3.3 Remove the FASTREPLY branches from `RunPendingAiTurnService` (and `FastReplyTurnRunner` from its constructor), `SendConversationReplyService`, `SendApiMessageService` and `ConversationMessenger`; verify their existing tests for WhatsApp, Instagram and web pass unchanged and the FastReply cases are deleted
- [x] 3.4 Remove `test_thread` / FastReply from `JdbcActivityRepository`, `JdbcSupervisorRepository`, `SupervisorLevers`, `SupervisorText` and the owner agent prompt in `AnthropicOwnerAdminGateway`, and `testThread` from `ConversationController`'s response; verify `SupervisorLeversTest`, `AnthropicOwnerAdminGatewayTest` and `ConversationControllerTest` pass
- [x] 3.5 Verify `grep -rnE 'FASTREPLY|FastReply|fastreply|test_thread|testThread' backend/*/src` returns only V120, V128 and V129, then run core-domain, core-application, adapter-external, adapter-persistence, adapter-web and app-bootstrap tests (after `mvn -q -DskipTests install` of the lower modules) with no new failures beyond the two known `SpendRepositoriesIT` ones

## 4. Dashboard

- [x] 4.1 Delete `app/dashboard/bots/[id]/settings/FastReplyPanel.tsx` and `app/api/bots/[id]/fastreply/route.ts`, and remove the panel from the assistant page
- [x] 4.2 Remove FastReply handling from the conversations page (`isFastReply`, label, badges, test-thread badge), `testThread` from `lib/conversation-row.ts` and `app/api/bots/[id]/conversations/route.ts`, and every `fastReply*` key from `lib/translations.ts` in en, es and va
- [x] 4.3 Verify `grep -rnE 'FASTREPLY|FastReply|fastreply|testThread' frontend/app frontend/lib frontend/components` (excluding `lib/generated`) returns nothing, `npx tsc --noEmit` shows no source errors, `npm run build` passes and lint shows no new errors

## 5. Router and deploy

- [x] 5.1 Remove the `/api/webhooks/fastreply/` location from `deploy/router/nginx.conf.template` and the FastReply assertion from `deploy/home/smoke-docs.sh`; verify the smoke script still runs cleanly with `bash -n` and the router image builds

## 6. Documentation

- [x] 6.1 Delete `getting-started/connect-fastreply.md` in en, es and pt-br and its sidebar entry in `docs-site/astro.config.mjs`; remove FastReply from the index, glossary, integrations, inbox, customer-memory and REST API pages in all three languages; verify the docs build (with its link check) passes and `grep -rli fastreply docs-site/src docs-site/astro.config.mjs` returns nothing
- [x] 6.2 Remove the "FastReply channel" section and FastReply mentions from `CLAUDE.md`, and add a "Removed 2026-12, see openspec change remove-fastreply-channel" line to the top of `docs/superpowers/specs/2026-09-27-fastreply-channel-design.md`; verify by reading the diffs
- [x] 6.3 Remove FastReply from the in-flight changes `assistant-supervisor`, `assistant-first-dashboard` and `account-secrets-one-door` (design decision 6), changing nothing else in them; verify `grep -rli fastreply openspec/changes` lists only this change and `openspec validate` passes for all four changes

## 7. Integration check

- [x] 7.1 Run the backend locally on a database seeded with a FastReply connection and conversation (migrated from V128): V129 applies cleanly, the dashboard lists the remaining conversations, a WhatsApp reply from the dashboard goes out through the stub, the owner thread answers a count question from `query_activity`, and `POST /api/webhooks/fastreply/x` through the router gives 404

## Workflow follow-up

- Deploy following the design's migration plan (dump, `deploy-home.sh --build`, checks, `deploy-docs.sh`).
- Archive the change after the production checks pass.
