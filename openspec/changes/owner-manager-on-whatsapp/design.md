# Design

## Context

See proposal.md for why. What shapes the approach:

- `OwnerAgentService` already runs both owner threads with the same tools. Linking, routing and
  `/reset` for WhatsApp still work; only `BotAdminLinkService.mint` refuses new links.
- There are two approval stores. The dashboard uses `assistant_proposals` (many pending, 7 days,
  compare-and-set). WhatsApp uses `pending_owner_actions` (one per thread, 10 minutes, exact YES,
  anything else cancels).
- `GATED_TOOLS` is a set of four names. Any tool not in it is dispatched, so a new tool is
  ungated by default. `configure_automation` is ungated.
- `WabaWebhookController` reads `interactive.list_reply` but not `interactive.button_reply`.
- Buttons are handled before the owner branch in `ingestFor`, and a label containing "cancelar"
  counts as a marketing opt-out (`MarketingOptOutKeywords`).
- Voice notes are transcribed before the owner branch, so a note transcribed as exactly "sí"
  currently executes a pending action.

## Goals / Non-Goals

**Goals:**
- One approval path and one policy for both surfaces.
- A new tool cannot run without someone choosing its level.
- No model call between the owner's answer and the action.

**Non-Goals:**
- Changing the code, token or lockout of the link handshake.
- Showing WhatsApp proposals in the dashboard thread, or the reverse.
- Multi-instance safety beyond what the proposals' compare-and-set already gives.

## Decisions

### D1. Reopen the handshake; confirm at the login address
`mint` drops the `whatsapp_admin_frozen` check. The one-time code, the hashed 15-minute token and the
lockout stay. The confirmation is now sent by `AccountSecurityNotifier` (platform mail) to the
account's login address, read from `UserRepository` when the code is texted. It no longer uses the
bot's own mailbox or `notificationEmail`. Decided by the owner of the project on 2026-12-26.

This is stronger against someone with a dashboard session: they can edit the notification email and
the bot's mailbox, but not the login address. It has one cost: until now the "phone linked" alert went
to a different mailbox from the confirmation. To keep a second witness, `AdminLinkAlerts` also sends
its alerts to the bot's notification email when it is set and differs from the login address. Its text
no longer says the link was confirmed from the notification mailbox.

Platform mail can be off on a self-hosted instance (`MAIL_FROM` unset). `AccountSecurityNotifier`
gains `available()`. `LinkStatus` replaces `emailTransportConnected` and `notificationEmailSet` with
`whatsappConnected`, `relayOnly` and `confirmationEmailAvailable`; `mint` refuses with 409 when one is
missing. A failed send keeps the code alive and is said in the chat, as today.

### D2. `OwnerActionPolicy`: an exhaustive map in code
One class maps every tool name to `DIRECT` or `APPROVAL`. `OwnerAgentService` asks it before
dispatching; an unmapped name returns an error to the model and runs nothing. A test compares the
map with the tools the gateway declares in each mode, so adding a tool without a level fails the
build. `GATED_TOOLS` is removed.

| Level | Tools |
|---|---|
| DIRECT | every read; owner memory; owner reminders; background tasks; the four supervisor levers; `offer_connection`; `create_calendar_event` |
| APPROVAL | `send_email`, `reply_email`, `update_calendar_event`, `cancel_calendar_event`, `configure_automation`, `propose_automation_change`, `propose_knowledge_entry` |

`configure_automation` moves to APPROVAL because an automation can message customers. It is staged
through `ProposalDrafts.automationChange`, and the duplicate `propose_automation_change` stays only
where wakes need it. Dashboard-only actions have no tool at all, so there is nothing to map.
- *Alternative: levels in the prompt.* Rejected: a prompt is not a limit.

### D3. WhatsApp uses `assistant_proposals`
`stage` writes a proposal for either surface, with `owner_conversation_id` set to the thread the
owner is writing in. Knowledge and automation proposals asked for on WhatsApp are answered there,
no longer on the dashboard. Approving runs `AssistantProposalService.approve`, which already has
the double-run guard, the ledger and the report. A wake still stages on the dashboard thread.

`pending_owner_actions` is no longer written or read. A row pending at deploy time lives at most 10
minutes and simply never runs. `/reset` and unlink decline the thread's pending proposals instead.
`AssistantProposalUseCase` gains a call that settles by proposal id for a verified WhatsApp owner.

### D4. Reply buttons carry the proposal id
`WhatsappGateway.sendReplyButtons(phoneNumberId, to, body, buttons)`. Ids are
`OWNER_APPROVE:<proposalId>` and `OWNER_DECLINE:<proposalId>`; titles are Approve / Decline,
Aprobar / Rechazar, Aprovar / Rebutjar. **Never "Cancelar"**: it is an opt-out keyword.

WhatsApp limits a button body to 1,024 characters. A longer summary is sent in full as ordinary
messages first, then a short button message. The text is never shortened silently. If the button
message fails, the proposal is declined and the manager says it could not ask.

The code sends the buttons after the model's reply; the model is not trusted to repeat the summary.

### D5. Owner buttons are settled first
In `ingestFor`, a payload with an `OWNER_` prefix is handled right after the relay-only check,
before every other button branch. It is settled only if the sender is the bot's live linked phone
and the proposal belongs to that bot and thread. Otherwise it is dropped with an id-only log line:
no opt-out, no model turn.

### D6. Typed answers
An exact YES / SI / SÍ typed as text approves when exactly one proposal is pending on the thread and
it is under 10 minutes old. If several are pending or it is older, the buttons are sent again. An
exact NO declines under the same rule. Anything else is an ordinary message and leaves proposals
pending. A voice note skips this step completely.

## Risks / Trade-offs

- **[Risk] Someone else holds the owner's phone or SIM.** → No billing, keys, deletion or ownership
  in chat; linking and unlinking email the login address; unlinking from the dashboard is immediate.
- **[Risk] Someone holds the login mailbox.** → They could already reset the password. The alert to the
  notification email is the second witness.
- **[Risk] An old Approve button is tapped days later.** → It names the action, runs once, expires
  after 7 days, and is refused after a reset or unlink.
- **[Risk] A customer's text persuades the manager to propose something.** → The owner sees the
  exact effect, and the text comes from code, not from the model's reply.
- **[Trade-off] Automation changes take one more tap.** Accepted: they can reach customers.
- **[Trade-off] An owner whose only WhatsApp number is the bot's number cannot link it.** They use
  the dashboard thread, and the card says so.

## Migration Plan

1. Deploy backend, then frontend. No schema change.
2. On an ExpressAi-owned assistant: link, ask by text and by voice, approve, decline, double tap.
3. Rollback: redeploy the previous version. Existing links keep working on both versions; proposals
   pending on WhatsApp cannot be answered after a rollback and expire.
