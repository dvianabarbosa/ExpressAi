# Tasks

**Backend verification needs fresh jars first.** Before trusting a per-module test run, run
`mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external`.

**Selecting tests:** use commas plus `-Dsurefire.failIfNoSpecifiedTests=false`. The form `A+B` runs
nothing.

**Frontend verification:** run `npx tsc --noEmit`, `npm run lint` and `npm run build` in
`frontend/`, plus the browser checks each task names, against `npm run dev` with a local backend
(see the local full-stack setup).

## 1. Schema and domain foundations

- [x] 1.1 Add migration `V127__assistant_supervisor.sql` with:
  - the conversation columns (`supervisor_note`, `supervisor_note_at`, `flag_reason`, `flagged_at`,
    `owner_read_at`), `messages.origin`, the bot email toggles (default true) and
    `owner_action_log.actor` (default `OWNER`)
  - the tables `assistant_proposals`, `bot_knowledge_entries`, `supervisor_state`,
    `supervisor_wakes` and `supervisor_briefs`
  - an index on `conversations(bot_id)` if it is missing

  Leave the view out; it comes in group 3. Verify: a persistence IT boots Flyway on a fresh
  Postgres and the app starts against a copy of the V126 schema.
- [x] 1.2 Add `ConversationChannel.DASHBOARD` and make every `switch` over the channel handle it.
  Verify: the build compiles with no unhandled-switch warnings, and a unit test confirms
  `fromString("dashboard")` parses.
- [x] 1.3 Add supervisor note, flag and read-marker behaviour to `Conversation`:
  - `leaveSupervisorNote(text, now)` (≤ 500 chars)
  - `activeSupervisorNote(now)` (24 h expiry)
  - `clearSupervisorNoteIf(at)` (compare-and-clear)
  - `flag(reason, now)`, `clearFlag()` and `markOwnerRead(now)`

  Map them in the JPA entity. Verify: domain unit tests cover expiry at exactly 24 h, replace,
  compare-and-clear with a newer note surviving, and over-length rejection, and a persistence IT
  round-trips them.
- [x] 1.4 Add the `actor` field to the owner action log entry. Map `SUPERVISOR`/`OWNER` and keep
  existing writers defaulting to `OWNER`. Verify: the persistence IT round-trips both, and the
  existing `owner_action_log` tests still pass.

## 2. Owner thread on the dashboard (delivery port and API)

- [x] 2.1 Introduce the `OwnerThreadMessenger` port. The WhatsApp implementation keeps today's
  bubble + `sendText` + `recordIfAbsent`. The DASHBOARD implementation only appends the bubble.
  Route these through it:
  - `OwnerAgentService.deliver`
  - owner reminders in `SendOneShotRemindersService`
  - background-task delivery in `RunOwnerTaskService`
  - the email-reply alerts in `DetectEmailRepliesService`

  Verify: unit tests run each caller against a bot with **no** WhatsApp number and a DASHBOARD
  owner thread with no exception and no WhatsApp call, and the existing WhatsApp tests still pass.
- [x] 2.2 Create the DASHBOARD owner thread lazily: one per bot, kind `OWNER_ADMIN`, jid
  `<botId>@dashboard`. On creation, copy `customer_memory` once from the live WhatsApp
  `OWNER_ADMIN` thread. Verify: unit tests for first open (created plus memory copied), a second
  open (same row, no second copy), and a bot without a WhatsApp admin thread.
- [x] 2.3 Exclude `channel = DASHBOARD` from `VISIBLE_TO_OWNER`, and audit the other
  `OWNER_ADMIN` query sites (metrics, broadcasts, announcements, alerts, muted-contact, burst
  worker pause exemption) for anything WhatsApp-specific. Verify: a persistence IT shows the
  DASHBOARD thread absent from the conversation list, the paused count and weekly metrics after
  30 owner messages.
- [x] 2.4 Add the owner-thread endpoints:
  - `GET /api/bots/{id}/owner-thread?after=`: messages, pending proposals, unread
  - `POST …/messages`: USER bubble + `pending_ai_turns` row → 202
  - `POST …/read`
  - `POST …/reset`: `resetAiContext` + cancel pending proposals, with a ledger row each

  Verify: controller tests for 404 on another owner's bot, 400 on blank or over-long text, the
  202 path and the reset outcome, and a service test that the burst worker runs the turn and the
  reply lands on the DASHBOARD thread.
- [x] 2.5 Add `ownerUnread` to `BotResponse`, counting ASSISTANT messages after `owner_read_at` on
  the DASHBOARD thread. Verify: a controller test with two proactive posts gives 2, then 0 after
  `read`.
- [x] 2.6 Freeze WhatsApp admin: `BotAdminLinkUseCase` returns 409 `whatsapp_admin_frozen` when
  minting a code for a bot with no live admin phone, and existing links are unchanged. Verify:
  service tests for both cases, and the existing admin-link tests still pass.

## 3. Activity journal and exact counts

- [x] 3.1 Set `messages.origin = 'BULK'` in `SendAnnouncementService`,
  `SendContactBroadcastService`, `SendDailyRemindersService`, `SendAppointmentRemindersService`,
  `SendOneShotRemindersService` (customer threads) and `RunDueAnnouncementSchedulesService`.
  Verify: each service's test asserts the stored message is marked BULK, and a channel reply test
  asserts null.
- [x] 3.2 Add the `assistant_activity` view in a migration: a `UNION ALL` over messages,
  conversation events, voice calls, paid payments and supervisor actions, excluding owner threads,
  `test_thread` and hidden rows. Verify: a persistence IT seeds one of each source and asserts the
  kind and channel of every row, including that owner and test threads are absent.
- [x] 3.3 Implement `ActivityRepository.counts(botId, from, to, kinds, groupBy)`. It resolves
  periods in `bot.zone()`, refuses periods over 366 days, and computes "unanswered" at query time
  (10 min, not paused). Verify:
  - a persistence IT where counts equal direct SQL counts
  - a Monday-to-Sunday boundary test in `Europe/Madrid` across a DST change
  - unanswered on a paused thread equals 0
  - a two-bots-one-account isolation test
- [x] 3.4 Add the `query_activity` tool to `OwnerAgentToolkit`'s read tools, with the tool schema
  in the owner gateway. Verify: a toolkit test renders per-channel replies for last week, and the
  over-366-day refusal message.

## 4. Reader sub-agent (`delegate_read`)

- [x] 4.1 Add the `ReaderAiGateway` port and its Anthropic adapter: customer-chat model, no
  tools, 30 s timeout, `max_tokens` 600, `usageMeter.admit()` first, usage reported. Verify: an
  adapter test with a stubbed HTTP client checks the request shape, the timeout and the metering
  call.
- [x] 4.2 Implement the `delegate_read` service: select ≤ 40 conversations by period, channel and
  flagged; the last 30 messages each; caps of 2 000 / 60 000 chars; untrusted wrapping; result
  truncated to 1 500 chars. If the remaining turn budget is too small, return
  "too large — start a background task". Verify: unit tests for the caps, the truncation, the
  bot scoping and the budget fallback.
- [x] 4.3 Register `delegate_read` in owner chat, `Mode.TASK` and (later) `Mode.WAKE`, and tell the
  owner prompt to use it instead of repeated `read_conversation`. Verify: a toolkit or dispatch
  test, and the owner prompt snapshot updated.

## 5. Supervisor levers and the note in channel turns

- [x] 5.1 Add `supervisorNoteContext` to `AiGateway.AiRequest` and render it in
  `AnthropicAiGateway`'s trailing block after CUSTOMER MEMORY, with the private, non-overriding
  heading. Verify:
  - an adapter test confirms a request with no note is byte-identical to the current request body
    (snapshot)
  - with a note, the section appears in the uncached trailing block only
- [x] 5.2 Read the note in the WhatsApp and Instagram turn builders through
  `activeSupervisorNote`. Compare-and-clear it after the reply is recorded. Verify:
  - each builder's test shows a note passed once, then absent on the next turn
  - a note left mid-turn survives
  - an expired note is not passed
- [x] 5.3 Read the note at the voice `/session` into `instructions`, `voiceInstructions` and
  `backendInstructions`, and consume it there. Verify: a `BuildVoiceSessionContextService` test with and without a note.
- [x] 5.4 Implement the four lever tools in the owner dispatcher (`leave_supervisor_note`,
  `pause_conversation`, `resume_conversation`, `flag_conversation`), with these scope rules:
  - same bot only
  - no owner or WEB threads
  - no resume of `paused_by_contact`
  - in `Mode.WAKE`, the event set only

  Each applied lever writes an actor-SUPERVISOR ledger row and posts one line through
  `OwnerThreadMessenger`. Verify: dispatcher tests for every refusal and for the ledger row and
  post on success.
- [x] 5.5 Add `DELETE /api/conversations/{id}/supervisor-note` and `DELETE …/flag`, and expose the
  note and flag on the conversation DTOs. Verify: controller tests for ownership 404 and the
  cleared state.

## 6. Proposals and knowledge entries

- [x] 6.1 Implement `assistant_proposals`:
  - staging from the DASHBOARD thread's gated tools (`send_email`, `reply_email`) and the new
    `propose_automation_change` / `propose_knowledge_entry`
  - approve as a compare-and-set PENDING→EXECUTING, then execution through the existing
    per-tool code (20/day email cap, ledger)
  - decline as CANCELLED
  - a one-minute expiry tick at 7 days

  Keep the YES gate on WhatsApp threads. Verify: service tests for double approve (one
  execution), decline, expiry with its ledger row, and the WhatsApp YES path unchanged.
- [x] 6.2 Add `POST /api/bots/{id}/proposals/{pid}/approve` (optional `{text}` for knowledge
  entries) and `…/decline`. Verify: controller tests for ownership 404, unknown proposal 404,
  already-decided 409 and edited text stored.
- [x] 6.3 Implement `bot_knowledge_entries`: domain + repository + CRUD endpoints
  `/api/bots/{id}/knowledge-entries`, with `BotKnowledgeLoader` appending them as one
  `TextKnowledge("assistant notes")`. Verify:
  - a loader test where an approved entry appears in the knowledge a channel turn receives
  - controller tests for CRUD and the body cap at 2 000 chars

## 7. Wakes, daily brief and urgent emails

- [x] 7.1 Add `SpendGuard.usedFraction` (default 0) and implement it in `SpendBudgetService` from
  the cached budget: 0 when uncapped or unreadable. Verify: unit tests for 0%, 50%, uncapped and
  ledger failure.
- [x] 7.2 Add the supervisor scheduler (one-minute tick behind `expressai.supervisor.enabled`). It
  reads cursors in `supervisor_state` for HANDOFF events, unanswered customers and paid payments,
  and coalesces 5-minute `supervisor_wakes` rows per bot. It applies the 12/day budget (by
  `bot.zone()` date) and the 50% rule, marking SKIPPED with the reason. Verify: unit tests with a
  fixed clock for:
  - coalescing three handoffs into one wake
  - the thirteenth wake skipped
  - 50% skipped
  - the flag off doing nothing
  - the WhatsApp digest's own rows untouched
- [x] 7.3 Add `OwnerAiGateway.Mode.WAKE` (tools: read, `query_activity`, `delegate_read`, levers,
  `propose_*`; wake addendum prompt; no history; 6 rounds / 60 s) and the claim-before-run worker
  on a dedicated single-thread `supervisorExecutor`, with `SpendAttribution.forBot` inside the
  task, the `NOTHING_TO_REPORT` sentinel (no post), and failure of RUNNING rows after 15 min.
  Verify: service tests for claim, the sentinel, a post to the DASHBOARD thread, the event-set
  scope passed to the dispatcher, and stale recovery.
- [x] 7.4 Implement the daily brief: claim `supervisor_briefs(bot_id, local_date)` at ≥ 08:00 in
  `bot.zone()`, skip a previous day with no activity, and post counts from `ActivityRepository`.
  Under budget and the 50% rule, add one narrative + knowledge-gap call (may stage knowledge
  proposals); otherwise post counts only with no model call. Verify:
  - tests for a normal day, a quiet day (nothing), a counts-only brief at 60% of the cap, one brief
    per day across restarts, and a non-Madrid timezone
- [x] 7.5 Add the `OwnerAssistantNotifier` port and its SMTP/SES implementation: the brief email,
  and coalesced urgent emails (handoff, unanswered) at most every 15 minutes per bot.
  - Recipient: `notification_email`, else the login email.
  - The per-bot toggles are honoured.
  - The email links to the conversation in the dashboard.

  Verify: unit tests for coalescing, the toggles off, the recipient fallback, and an email sent at
  60% of the cap with no model call.
- [x] 7.6 Update the owner-agent prompt and `bot_context` so the assistant presents itself as the
  supervisor of its channels: it knows its levers and their limits, uses `query_activity` for
  numbers and `delegate_read` for reading, and proposes instead of acting outside the levers.
  Verify: prompt snapshot tests for CHAT and WAKE.

## 8. Dashboard UI

- [x] 8.1 Turn `TestChatPanel` into a two-mode panel: "Talk to it as a customer" (unchanged) and
  "Ask about your business". Add the Next proxy routes for the owner-thread endpoints. Verify in
  the browser: switching modes keeps the test transcript, and the owner thread loads for an
  assistant with no channel.
- [x] 8.2 Build the owner-thread view:
  - message list
  - working indicator
  - polling (3 s while a turn is pending, 15 s otherwise, paused when the tab is hidden)
  - honest failure message
  - reset with confirmation
  - read stamping on open
  - the brief/urgent email toggles

  Verify in the browser against the local backend with the Anthropic stub: a slow reply appears
  without a reload, and a failure keeps the owner's message.
- [x] 8.3 Build proposal cards: exact summary, Approve/Decline, an editable text area for
  knowledge entries, and the done/declined/expired states. Verify in the browser: approve a
  knowledge entry with edited text, then find it in Settings → General.
- [x] 8.4 Show the unread count on the assistant list, the summary and the sidebar from
  `ownerUnread`. Verify in the browser: a proactive post raises the count, and opening the thread
  clears it.
- [x] 8.5 Show the flag (with its reason) and the active supervisor note on the conversation list
  and thread view, each with a clear action. Verify in the browser: clearing each one updates the
  view and the API state.
- [x] 8.6 Add the "Assistant notes" knowledge-entries section to Settings → General, under the
  knowledge documents (list, add, edit, delete). Verify in the browser: CRUD round-trips.
- [x] 8.7 Change the WhatsApp admin-access card: an existing link is shown as today; otherwise
  there is no code button and the card points to "Ask about your business". Verify in the browser
  for a linked and an unlinked assistant.
- [x] 8.8 Add every new string in en, es and va in `lib/translations.ts`, using "assistant" wording
  per the assistant-first convention. Verify with `tsc` (translation keys typed) and a visual pass
  in es.

## 9. Documentation and integration checks

- [x] 9.1 Update `CLAUDE.md`:
  - a new "Assistant supervisor" section covering the DASHBOARD owner thread, the
    `OwnerThreadMessenger` rule ("never `whatsapp.sendText` on an owner thread directly"), the
    supervisor note in the trailing context, lever scope, proposals, the journal view, `origin`
    for bulk senders, and the wake budget and 50% rule
  - the owner admin agent section marked as frozen

  Verify by reading the diff.
- [x] 9.2 Run the end-to-end local check with `expressai.supervisor.enabled=true` and the
  Anthropic stub:
  - a WhatsApp handoff produces one wake, a post on the owner thread and an urgent email (log
    mailer)
  - a supervisor note reaches the next WhatsApp turn exactly once
  - `query_activity` matches a direct SQL count

  Record the results in this task.

  Results (2026-12-08, local stack, fake Anthropic/Graph server and an SMTP sink as the mailer):
  one handoff produced one wake (DONE), one owner-thread post and one urgent email linking to the
  conversation; the note appeared in the first following WhatsApp prompt only, outside the cached
  system block, and in no outbound message; `query_activity` gave 4 assistant replies and 4
  customer messages, equal to the SQL count.
- [x] 9.3 Run the full backend suite and the frontend checks (`tsc`, lint, build). Verify that
  everything is green, or record known pre-existing failures (e.g. the `SpendRepositoriesIT`
  ordering leak) by name.

  Results (2026-12-08): backend core-domain 459, core-application 1678, adapter-external 327,
  adapter-web 321, app-bootstrap 8, all green; adapter-persistence 209 with 2 known failures,
  `SpendRepositoriesIT.accountsListsEveryBotOwnerEvenWithoutSpend` and
  `.voiceSecondsAndAccountsResolve` (leftover rows from another test). `next build` is clean;
  `tsc` reports one error in the generated `.next/dev/types/validator.ts` and none in source. `eslint` reports 7 errors and 3 warnings, none on lines this change added.

## Workflow follow-up

- Deploy with `expressai.supervisor.enabled=false`, walk through owner chat, counts, proposals and
  a note on an ExpressAi-owned assistant in prod, then turn the flag on and watch `/admin/spend`
  and the `[supervisor]` logs for a week (design.md Migration Plan).
- Archive the change after the prod walk-through.
- Phase 2 (PWA + web push) and phase 3 (remove WhatsApp admin, close PR #158) are separate changes.
