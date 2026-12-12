# Proposal

## Why

The owner builds an assistant (`assistant-first-dashboard`), but that assistant only answers
customers, one channel thread at a time. The brain that can see the whole business, the owner admin
agent, is reachable only from a WhatsApp phone the owner links and confirms by email. Most owners
never do it, and nothing watches the channels on the owner's behalf. The product promise is one
assistant that runs the business's channels and keeps the owner informed. So the assistant the
owner creates has to become the coordinator above its channels, reachable from the dashboard, and
proactive.

## What Changes

- **The assistant becomes the supervisor of its channels.** The WhatsApp, Instagram and
  voice agents keep answering customers exactly as they do today. Above them, the assistant watches
  what happens on every channel, answers the owner, and acts within fixed limits.
- **New: the owner talks to the assistant in the dashboard.** The assistant's page gets a second
  chat mode, "Ask about your business", next to the existing test chat ("Talk to it as a
  customer"). This owner conversation is persisted, belongs to the assistant (not to a phone
  number), keeps the owner memory, and needs no WhatsApp link.
- **New: an activity journal and exact numbers.** The assistant answers "how many messages did we
  reply to last week, per channel?" from database counts, not by reading transcripts. The journal
  is read from tables the channels already write (messages, conversations, voice calls, handoff and
  visit events, usage). No channel code emits anything new.
- **New: delegation that controls context.** When a question needs conversations to be read ("what
  were customers unhappy about this week?"), the assistant hands the reading to a sub-agent that
  works in its own context and returns only a short summary. The existing background tasks stay
  for longer work.
- **New: supervisor levers, with autonomy limited to the supervisor level.** On its own, the
  assistant may (a) leave a private **supervisor note** on one conversation, which that thread's
  next channel turn reads, (b) pause or resume the assistant on one conversation, and (c) flag a
  conversation for the owner. It **proposes**, and the owner approves with a button: every change
  to the assistant's configuration or knowledge, and every outward-facing action (emails). It
  never writes to a customer itself.
- **New: proactive wakes.** The assistant wakes on owner messages, on journal events that pass a
  deterministic filter (handoff, failed reply, spend-cap warning, order), and once a day for a
  brief. Most events end at the filter and cost nothing.
- **New: reaching the owner without WhatsApp.** In this change, proactive output lands in the owner
  conversation in the dashboard (an inbox with an unread count) and goes out by email: a daily
  brief, and an immediate email for urgent items.
- **Spend: channels come first.** Supervisor spend counts toward the account's monthly AI spend cap.
  Proactive wakes stop once the account has used 50% of its cap. Chat the owner starts still works
  up to the cap, so whatever is left above 50% stays for the channels.
- **The channels change in one place only:** each channel turn reads its thread's supervisor note,
  if there is one, into the uncached trailing context (like `CUSTOMER MEMORY`). With no note the
  turn is identical to today's.
- **WhatsApp admin access is frozen, not removed.** Existing linked owners keep it. The dashboard
  stops offering new links once the owner conversation ships. Removal comes in a later change.

Later phases, not in this change:
- **Phase 2:** an installable PWA with web push, so the owner gets urgent items on their phone.
- **Phase 3:** removing WhatsApp admin access: the link flow, link codes, email confirmation,
  OWNER_ADMIN routing. This also closes the owner hub number spec (PR #158).

Also out of scope: any change to how channel agents answer customers, the assistant writing to
customers itself, live human transfer, and per-channel prompts generated from the assistant
description.

## Capabilities

### New Capabilities
- `assistant-supervisor`: the assistant as the coordinator above its channels. When it wakes, what
  it may do on its own (supervisor note, pause and resume, flag), what it may only propose, how a
  supervisor note reaches a channel turn, delegation to reader sub-agents, the daily brief and
  urgent emails, and the spend rule that keeps channels first.
- `owner-assistant-thread`: the owner's persisted conversation with their assistant in the
  dashboard. One per assistant, independent of any phone number. Owner memory, approval of
  proposals, the unread inbox, history and reset, and how it coexists with legacy WhatsApp admin
  threads.
- `activity-journal`: what the assistant can know about its channels' activity. The typed journal
  derived from existing tables, the exact counts the assistant answers with, and the guarantee that
  customer-written content reaches the supervisor only as untrusted data.

### Modified Capabilities
<!-- None: openspec/specs/ has no capabilities yet. assistant-first-dashboard's test chat is not
     archived; this change adds a second mode next to it without changing its requirements. -->

## Impact

- **Backend**:
  - The coordinator reuses `OwnerAgentService`, `OwnerAgentToolkit` and `OwnerAiGateway`. It gains
    a delivery path that is not WhatsApp: it writes the reply to the dashboard thread and does not
    call `whatsapp.sendText`.
  - New conversation kind for the dashboard owner thread.
  - New tools: `query_activity`, `delegate_read`, `leave_supervisor_note`, `pause_conversation`,
    `resume_conversation`, `flag_conversation`.
  - A wake worker on its own executor, and a daily-brief scheduler.
  - `AiGateway.AiRequest` gains a supervisor-note field. The WhatsApp, Instagram and voice
    turn builders pass it.
  - `SpendGuard` gains a usage-fraction read for the 50% rule.
  - A platform-mail notifier for briefs and urgent items.
  - New REST endpoints for the owner thread, approval and the inbox.
  - Migration V127 and later.
- **Frontend**:
  - `app/dashboard/bots/[id]/TestChatPanel.tsx` becomes a two-mode panel.
  - The new owner-chat UI shows proposal cards with Approve/Decline and the unread count.
  - Conversation views show the flag and the supervisor note.
  - The WhatsApp admin-access card no longer offers new links.
  - Translations in en, es and va.
- **Cost**: owner turns and proactive wakes run on the owner-agent model (Sonnet). Reader sub-agents
  run on the customer-chat model (Haiku). Everything is metered through `SpendAttribution` and
  bounded by the cap rule above.
- **Docs**: `CLAUDE.md` (owner admin agent section, new supervisor section), and the user guide
  later.
