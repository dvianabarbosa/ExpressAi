# Design

## Context

See proposal.md for the why. The requirements are in `specs/assistant-supervisor`,
`specs/owner-assistant-thread` and `specs/activity-journal`. The current state that shapes the
approach:

- **The owner brain exists.** `OwnerAgentService` runs owner turns.
  - It is routed from `RunPendingAiTurnService` for `ConversationKind.OWNER_ADMIN` threads.
  - Its toolset is in `OwnerAgentToolkit`. The read tools include `get_bot_metrics`,
    `list_conversations` and `read_conversation` (wrapped as untrusted).
  - It uses `OwnerAiGateway` with `Mode.CHAT` / `Mode.TASK`, on Sonnet (`ANTHROPIC_ADMIN_MODEL`).
  - Turn budgets: 50 s per owner turn, under the burst worker's 300 s join.
  - Gated actions are YES replies on `pending_owner_actions`, whose PK on `conversation_id` allows
    one action per thread. Outcomes go to `owner_action_log`.
- **Delivery is WhatsApp-only.** `OwnerAgentService.deliver` appends the ASSISTANT bubble and then
  calls `whatsapp.sendText(...)`. Owner reminders (`SendOneShotRemindersService`),
  conversation-alert digests, email-reply alerts and background-task reports also send on
  WhatsApp.
- **Owner threads are excluded at the query level.** About 36 references to `OWNER_ADMIN` across
  persistence and application code keep owner threads out of metrics, collection sends and lists.
  `JpaConversationRepository.VISIBLE_TO_OWNER` decides when an unlinked owner thread shows in the
  dashboard.
- **The channel prompt has an uncached trailing block.** `AiGateway.AiRequest.customerMemoryContext`
  is appended there by `AnthropicAiGateway`. The cached per-bot prefix (personality, knowledge)
  stays separate. Customer turns are built by:
  - `IngestIncomingWhatsappMessageService.customerTurnContext` (WhatsApp, `CustomerTurnContext`)
  - `IngestIncomingInstagramMessageService` (Instagram)
  - `BuildVoiceSessionContextService` (voice)
- **Records the journal can be derived from:**
  - `messages` (role, `manual_reply`, delivery status)
  - `conversations` (channel, kind, `test_thread`, paused state)
  - `owner_conversation_events` (NEW_CUSTOMER / RETURNING / HANDOFF / MUTED_CONTACT)
  - `voice_calls` (`conversation_id`, duration)
  - `payments`
  - `owner_action_log`

  Messages carry no marker for bulk sends.
- **Spend.** `SpendGuard` exposes only `capReached`. `SpendBudgetService.forUser` already computes
  spent and cap. Platform email goes through SMTP/SES notifiers, for example
  `SmtpOwnerSpendNotifier`.
- **Frontend.**
  - `app/dashboard/bots/[id]/TestChatPanel.tsx` with the `/api/bots/[id]/test-chat` proxy.
  - Nothing uses SSE or WebSockets. Live views poll.
- **Infrastructure.** One app instance on the home server. Executors are single-threaded per
  feature. Flyway runs in order with out-of-order disabled, and the last migration is V126.

## Goals / Non-Goals

**Goals:**
- Reuse the owner agent as the supervisor brain. One brain, three modes: owner chat, proactive
  wake, background task.
- Channel turns change by exactly one optional trailing-context field.
- Fail closed on owner-thread exclusion. A new kind of owner thread must not leak into customer
  metrics, lists or sends by default.
- Enforce every limit in code, not in the prompt: lever scope, wake budget, cap rule, proposal
  gate.

**Non-Goals:**
- Real-time transport (SSE or WebSocket). Polling is enough at this scale.
- A rolling summary or compaction of the owner thread's history. The existing history window
  stays.
- Multi-instance safety for the wake scheduler. It stays single-instance like the burst worker.
- Generating per-channel prompts from the assistant description.
- Phase 2 (PWA push) and phase 3 (removing WhatsApp admin).

## Decisions

### 1. The dashboard owner thread is an `OWNER_ADMIN` conversation on a new `DASHBOARD` channel

The owner thread is a `conversations` row with kind `OWNER_ADMIN`, a new
`ConversationChannel.DASHBOARD`, and jid `<botId>@dashboard`. It has one row per bot and is created
on first open.

- **Why:** every existing exclusion keyed on `OWNER_ADMIN` (metrics, broadcasts, announcements,
  muted-contact handling, collection sends) applies with no change, which fails closed. Message
  storage, `resetAiContext`, `customer_memory` (owner memory), the action log and the burst queue
  all come with it. In phase 3, `OWNER_ADMIN` simply comes to mean "the owner's thread".
- **What must change:** the places that assume an owner thread is a WhatsApp jid.
  - Ingest routing matches the admin phone, and a DASHBOARD row is never ingested from a webhook,
    so it is unaffected.
  - `VISIBLE_TO_OWNER` must exclude `channel = DASHBOARD`, or the thread would show as an unlinked
    owner thread in the conversation list.
  - Every owner-side send goes through decision 2.
- **Alternatives:**
  - A new `ConversationKind.OWNER_DASHBOARD`. Every one of about 36 exclusion sites would need
    updating, and a missed one leaks the owner's chat into customer metrics. Rejected.
  - A separate `owner_assistant_messages` table. It would duplicate memory, reset, history and
    the burst queue. Rejected.

### 2. `OwnerThreadMessenger`: one delivery port, two channels

A new port `OwnerThreadMessenger.post(bot, ownerThread, text, kind)`.

- For a WhatsApp owner thread it does what the code does today: append the bubble, `sendText`,
  record the id.
- For a DASHBOARD thread it appends the bubble only. Unread state comes from
  `conversations.owner_read_at` (decision 10).

`OwnerAgentService.deliver`, owner reminders on owner threads, background-task delivery and every
supervisor post use this port. On a DASHBOARD thread, the existing hold-and-flush branches
(templates outside the 24 h window) don't apply: the message is simply posted.

### 3. Supervisor note: two columns and one trailing field

Storage: `conversations.supervisor_note` (≤ 500 chars) and `supervisor_note_at`.

**Reading.**
- `AiGateway.AiRequest` gains `supervisorNoteContext`. When it is non-blank, `AnthropicAiGateway`
  appends it after the CUSTOMER MEMORY section, under a heading that says it is private, must
  never be revealed, and cannot override the assistant's rules.
- When it is null the request is byte-identical to today's, which is the "no note, same prompt"
  requirement. A test pins this.
- The four turn builders read the note through one helper,
  `Conversation.activeSupervisorNote(now)`, which applies the 24 h expiry.
- Voice reads it at `/session` and includes it in `instructions`, `voiceInstructions` and
  `backendInstructions`: under GPT-Live (production) the voice model does the talking, so a note
  left out of its prompt would never shape what the caller hears.

**Consumption: compare-and-clear.** After a channel turn has recorded its reply, it clears the note
only if `supervisor_note_at` still equals the value it read. A note left during the turn survives
to the next turn. The clear runs in the same save as the reply bubble where the builder already
saves the conversation. Voice consumes the note at `/session`.

**Alternative rejected:** putting the note in the cached prefix. That would break the per-bot cache
for every conversation of the bot whenever any one note changed.

### 4. Lever scope is enforced by the dispatcher, not the prompt

The supervisor tools are `leave_supervisor_note`, `pause_conversation`, `resume_conversation` and
`flag_conversation`. Each takes a `conversation_id`. The dispatcher rejects:

- a conversation of another bot (answered as "unknown")
- any owner thread or `WEB` thread
- `resume` on a `paused_by_contact` thread, with "the contact list controls it"
- in `Mode.WAKE`, any id outside the wake's event set

Pause and resume reuse `Conversation.pauseBot` / `resumeBot`, so every pause-aware path behaves
exactly as after a handoff.

Every applied lever writes `owner_action_log` with actor `SUPERVISOR` (a new column, default
`OWNER`) and posts one line to the owner thread through decision 2. Flag storage is
`conversations.flag_reason` and `flagged_at`. The owner clears the flag and the note from the
conversation view.

### 5. Proposals: a new `assistant_proposals` table, multiple pending

`pending_owner_actions` keeps one action per thread (its PK) and a 10-minute TTL. That suits a
YES reply on WhatsApp, but not cards that wait days. So:

- **New table `assistant_proposals`:** `id` PK, `bot_id`, `owner_conversation_id`, `kind`,
  `payload` JSONB, `summary`, `status` (PENDING / EXECUTING / EXECUTED / CANCELLED / EXPIRED),
  `created_at`, `expires_at` (+7 days), `decided_at`.
- **Kinds in v1:** `SEND_EMAIL`, `REPLY_EMAIL`, `CONFIGURE_AUTOMATION`, `ADD_KNOWLEDGE_ENTRY`.
- **Approve** is a compare-and-set from `PENDING` to `EXECUTING`. A double click loses the race and
  gets the current state. The execution then reuses the code that `OwnerAgentService.execute`
  already runs per tool: same 20-per-day email cap, same ledger write. `ADD_KNOWLEDGE_ENTRY`
  accepts edited text in the approve body.
- **Decline** sets `CANCELLED`. A one-minute tick expires PENDING rows past `expires_at`.
- **On the DASHBOARD thread, gated tools stage a proposal instead of a `pending_owner_actions`
  row.** The YES text gate stays as it is for WhatsApp admin threads.
- In owner chat, `configure_automation` keeps running directly when the owner asks, as today. In
  `Mode.WAKE` it is only reachable as a proposal.

An approved action that could not be carried out (daily email cap, refused recipient) ends as
`FAILED`, so its card never reads as declined by the owner. The action log records it as cancelled,
like any action that did not run.

### 6. Knowledge entries: a DB table, not an uploaded document

New table `bot_knowledge_entries`: `id`, `bot_id`, `title`, `body` (≤ 2 000 chars), `source`
(OWNER / SUPERVISOR), `created_at`, `updated_at`.

`BotKnowledgeLoader` appends all of an assistant's entries as one `TextKnowledge("assistant
notes")`, so every channel sees them. CRUD lives in Settings → General under the knowledge
documents.

**Why not a generated upload:** document storage is S3, and the prod S3 key is currently invalid
(2026-12-07). A DB row has no external dependency.

**Cost:** an entry change invalidates the per-bot prompt cache once, just as editing the
personality does.

### 7. Activity journal: a SQL view plus one repository

**The view.** A Postgres view `assistant_activity(bot_id, conversation_id, channel, kind, at)` is a
`UNION ALL` over:

- `messages` joined to `conversations`:
  - USER becomes customer message.
  - ASSISTANT with `manual_reply` becomes owner reply.
  - ASSISTANT with `origin = 'BULK'` becomes bulk send.
  - Any other ASSISTANT message becomes assistant reply.
- The same messages, for visits: a first-ever customer message is a new customer, one after an
  hour of silence is a returning one. A handoff is the note every channel writes into the thread,
  marked `origin = 'HANDOFF'`. Not `owner_conversation_events`: only the WhatsApp turn writes
  those, and only for a bot with a linked admin phone, so most assistants would have none.
- A voice call's log bubble is marked `origin = 'CALL_LOG'` and is not a reply.
- `voice_calls`: one voice call per row, channel VOICE.
- Paid `payments`, attributed through their conversation.
- `owner_action_log` rows with actor SUPERVISOR.

The view filters out owner threads (`kind = 'OWNER_ADMIN'`), `test_thread` and hidden rows.

**Unanswered** is computed at query time, not stored: a USER message with no later ASSISTANT
message within 10 minutes on a thread not paused at query time.

**Bulk sends** get a new nullable column `messages.origin`, set to `BULK` by the bulk senders:
`SendAnnouncementService`, `SendContactBroadcastService`, `SendDailyRemindersService`,
`SendAppointmentRemindersService`, `SendOneShotRemindersService` and `RunDueAnnouncementSchedulesService`.
These are automations, not channel agents. Rows from before this change stay null and count as
replies, as the spec states.

**Reads.** `ActivityRepository.counts(botId, from, to, kinds, groupBy)` backs the `query_activity`
tool and the daily brief. Periods are resolved in `bot.zone()` and capped at 366 days.

**Indexes.** `messages(conversation_id, created_at)` and `voice_calls(conversation_id, started_at)`
exist. The migration adds an index on `conversations(bot_id)` if it is missing. If plans show
seq-scans at today's volumes, a materialised daily rollup is the follow-up. It is not needed now.

**Alternative rejected:** a written `activity_events` table fed by emit calls. That would mean
touching every channel path and backfilling history.

### 8. Reader sub-agent: `delegate_read`

`delegate_read(goal, period, channel?, only_flagged?, limit ≤ 40)`:

- An application service loads up to 40 matching customer conversations of the bot, the last 30
  messages of each, capped at 2 000 chars per conversation and 60 000 chars in total, wrapped as
  untrusted data.
- It makes one call through a new `ReaderAiGateway` (Anthropic, customer-chat model Haiku 5.5, no
  tools, 30 s timeout, `max_tokens` 600). The result is truncated to 1 500 chars.
- It calls `usageMeter.admit()` first and runs inside the caller's `SpendAttribution`.
- If the call would not fit the owner turn's remaining budget, the tool returns
  "too large — start a background task" and the existing `start_background_task` takes over.

Background tasks also get `delegate_read`.

**Alternative rejected:** letting the supervisor call `read_conversation` repeatedly. That is the
context blow-up this decision exists to prevent. `read_conversation` stays for a single thread.

### 9. Wakes: a scheduler, a single-thread executor, `Mode.WAKE`

**Scheduler.** A one-minute tick, behind the `expressai.supervisor.enabled` flag, collects
candidate events per bot from cursors kept in `supervisor_state(bot_id, …)`:

- new handoffs in the journal (decision 7), read by a time cursor
- unanswered customers not yet woken for
- newly paid payments

For each bot with events, it opens or extends a `supervisor_wakes` row. The row collects events
for 5 minutes from its first event, then becomes due.

**Before claiming,** the scheduler checks:
- the per-day budget (12 per bot per `bot.zone()` date, counted on `supervisor_wakes`)
- the 50% rule

If either fails, the row is marked SKIPPED with the reason, and its events stay in the journal for
the brief.

**Execution.**
- Due rows are claimed (claim-before-run) and run on a dedicated single-thread
  `supervisorExecutor`, never the shared `taskScheduler`.
- `SpendAttribution.forBot` is opened inside the task.
- The turn uses `OwnerAiGateway` in a new `Mode.WAKE`. Its context is `bot_context`, an event
  digest (ids, kinds, short untrusted excerpts), the open proposals and the owner memory. It has
  no chat history.
- The `Mode.WAKE` toolset is the read tools, `query_activity`, `delegate_read`, the four levers and
  the `propose_*` tools.
- Limits: 6 rounds and 60 s.
- If the model ends with the sentinel `NOTHING_TO_REPORT`, nothing is posted. Otherwise the final
  text is posted to the owner thread.

**Recovery.** A row stuck in RUNNING for 15 minutes is failed, the same rule as background tasks.

**No handoff goes unsaid.** When a wake with a handoff or a waiting customer is skipped (budget,
50% rule) or fails, the scheduler posts a fixed line naming them to the owner thread, with no
model. This is what keeps "the item still appears in the owner thread" true with urgent emails
turned off. A wake that answers `NOTHING_TO_REPORT` posts nothing, and the prompt forbids that
answer for those two events.

### 10. Daily brief, urgent emails and unread state

**Daily brief.**
- The one-minute tick claims `supervisor_briefs(bot_id, local_date)` (PK) once `bot.zone()` time
  is ≥ 08:00 and the previous local day has activity.
- The counts come from `ActivityRepository`.
- Under the 50% rule and the wake budget, one `Mode.WAKE`-style call adds the narrative and the
  knowledge-gap reading (`delegate_read` over the day's handoff and unanswered conversations, which
  may stage `ADD_KNOWLEDGE_ENTRY` proposals). Otherwise the brief is counts-only and makes no model
  call.
- The brief is posted through decision 2, then emailed.

**Urgent emails** are deterministic and have no model in the path.
- The same tick sees HANDOFF and unanswered events and sends one coalesced email per bot at most
  every 15 minutes (`supervisor_state.last_urgent_email_at`).
- They go out through a new `OwnerAssistantNotifier` port, implemented with the same SMTP/SES
  platform mail as `SmtpOwnerSpendNotifier`.
- Recipient: `notification_email`, else the account's login email.
- Toggles: `bots.supervisor_brief_email` and `bots.supervisor_urgent_email`, both default on and
  shown on the owner panel.

**Unread state.** `conversations.owner_read_at` on the DASHBOARD thread. Unread means ASSISTANT
messages after it. `POST …/owner-thread/read` stamps it. The count rides on `BotResponse`
(`ownerUnread`) so the list and sidebar need no extra call.

### 11. Owner-thread API and asynchronous turns

- `GET /api/bots/{id}/owner-thread?after=<messageId>`: messages, pending proposals, unread count.
  It creates the thread on first call and copies the owner memory from the live WhatsApp
  `OWNER_ADMIN` thread once.
- `POST /api/bots/{id}/owner-thread/messages`: records the USER bubble, enqueues a
  `pending_ai_turns` row and returns 202. The burst worker already routes `OWNER_ADMIN` to
  `OwnerAgentService` with its 50 s budget.
- `POST …/owner-thread/read` and `POST …/owner-thread/reset`. Reset calls
  `Conversation.resetAiContext` and cancels pending proposals, with a ledger row for each.
- `POST /api/bots/{id}/proposals/{pid}/approve` (optional `{text}`) and `…/decline`.
- `DELETE /api/conversations/{id}/supervisor-note` and `DELETE /api/conversations/{id}/flag`.
- `GET|POST|PUT|DELETE /api/bots/{id}/knowledge-entries`.

Every endpoint checks ownership through the existing `assertOwnedBy` and returns 404 for a bot the
caller does not own.

The panel polls `GET …?after=` every 3 s while a turn is pending, every 15 s while the panel is
open, and stops when the tab is hidden. A failed owner turn already posts an honest reply through
`deliver`. That path now goes through decision 2, so the dashboard shows it.

### 12. Freezing WhatsApp admin

- `BotAdminLinkUseCase` refuses to mint a new link code for a bot with no live admin phone, with
  409 `whatsapp_admin_frozen`.
- The admin-access card shows the existing link if there is one. Otherwise it points to "Ask about
  your business".
- Existing links, `/reset`, unlink and the YES gate are untouched.
- Supervisor posts go only to the DASHBOARD thread, even when a WhatsApp owner thread is live.

### 13. Spend: a usage fraction on `SpendGuard`

`SpendGuard` gains `default double usedFraction(String botId) { return 0; }`. `SpendBudgetService`
implements it from the cached `forUser` budget, returning 0 for uncapped accounts and when the
ledger cannot be read. That keeps the guard's fail-open rule: an unreadable ledger allows the wake,
and the hard cap still applies through `admit()`.

The scheduler and the brief check `usedFraction < 0.5`. Owner-started turns keep the existing
`capReached` check and reply.

## Risks / Trade-offs

- **[Risk] Injection crosses conversations through the supervisor.** A customer's text persuades
  the supervisor to put a note on another customer's thread or to propose an email.
  → Mitigations:
  - In `Mode.WAKE`, lever scope is limited to the wake's event set by the dispatcher (decision 4).
  - Every outward action is a proposal the owner approves.
  - Notes cannot widen the channel agent's rules, are capped at 500 chars, and are visible to the
    owner.
  - Owner chat can target any conversation, but the owner is present there.
- **[Risk] A missed WhatsApp assumption breaks the DASHBOARD owner thread.** A code path that
  calls `whatsappPhoneNumberId().orElseThrow()` on an owner thread throws for an assistant with no
  number. → Every owner-side send goes through `OwnerThreadMessenger`. The task list covers each
  current caller. Tests run an owner turn, a reminder, a background task and a digest against a
  bot with no WhatsApp number.
- **[Risk] Supervisor spend on FREE accounts.** Even with the 50% rule, 12 Sonnet wakes a day can
  reach $1 quickly. → Counts-only briefs and urgent emails make no model call. Wakes stay bounded
  at 6 rounds. Spend is watched in `/admin/spend` (supervisor calls carry the bot attribution).
  The per-day budget is one constant, easy to lower.
- **[Risk] Notes and pauses applied while the owner isn't looking.** → Every lever is posted and
  logged, can be undone in one click, and is limited to the thread the event was about.
- **[Trade-off] Polling instead of push.** Up to 15 s of latency for proactive posts while the
  panel is open. Phase 2's web push covers the case where the panel is closed.
- **[Trade-off] Bulk-send history is ambiguous.** Counts from before the migration include
  broadcasts as replies, and the spec says so.
- **[Trade-off] Single-instance scheduler.** This is consistent with the burst worker and the
  in-memory rate limiters. A second instance would double wakes and emails. It is already a known
  constraint of the deployment.

## Migration Plan

1. **V127, one migration (Flyway out-of-order is off):**
   - `conversations` gains `supervisor_note`, `supervisor_note_at`, `flag_reason`, `flagged_at`
     and `owner_read_at`.
   - `messages` gains `origin`.
   - `bots` gains `supervisor_brief_email` and `supervisor_urgent_email`, both default true.
   - `owner_action_log.actor` is added, default `OWNER`.
   - New tables: `assistant_proposals`, `bot_knowledge_entries`, `supervisor_state`,
     `supervisor_wakes` and `supervisor_briefs`.
   - New view `assistant_activity`.
   - New index on `conversations(bot_id)` if it is missing.
   - Every column is additive with no backfill.
   - `ConversationChannel.DASHBOARD` must be deployed before any DASHBOARD row exists. The backend
     ships before the frontend, which guarantees this.
2. **Deploy with `expressai.supervisor.enabled=false`.** The owner thread, `query_activity`,
   `delegate_read`, proposals, knowledge entries and the WhatsApp admin freeze go live. Channel
   turns are unaffected while no note exists.
3. **Walk through in prod** on an ExpressAi-owned assistant: owner chat, counts against a direct
   SQL count, approve and decline, a note consumed by a real WhatsApp turn.
4. **Set `expressai.supervisor.enabled=true`** to turn on wakes, briefs and urgent emails. Watch
   `/admin/spend` and the `[supervisor]` log lines for a week.
5. **Rollback:**
   - Turn the flag off to stop all proactive behaviour.
   - Clearing all notes (`UPDATE conversations SET supervisor_note = NULL`) returns channel turns
     to today's prompt exactly.
   - The schema is additive and can stay.

## Open Questions

- The exact copy of the daily brief and urgent email (en/es/va). It can be settled while building
  the templates.
- Whether proposals should also surface as a badge on the conversation they relate to. This is UI
  polish and doesn't change the contracts.
- When the wake budget (12/day) and the 15-minute urgent-email spacing should become per-plan
  settings. They are constants for now.
