# Proposal

## Why

An owner runs their business from their phone, but the assistant that manages their bot can only be
reached from the dashboard. New owners have not been able to link WhatsApp since 2026-12-09
(`assistant-supervisor` froze it, planning a PWA instead). This change reverses that decision: the
owner should be able to tell their manager what to do in the same app their customers use.

Approving from WhatsApp is also not good enough to build on. Only an exact "SÍ" runs an action,
"sí, envíalo" cancels it, and only one action can wait at a time.

## What Changes

- **WhatsApp linking is offered again** to every owner, per assistant, with the existing one-time
  code and an emailed confirmation. The dashboard owner thread stays. Both are the same manager.
- **The confirmation goes to the owner's login address**, sent by the platform. The assistant no
  longer needs an email account or a notification email for this. The "phone linked" alert also goes
  to the assistant's notification email when that is a different address.
- **One action policy.** Every manager tool has a level fixed in code: runs directly, or needs
  approval. A tool with no level is refused. Billing, API keys, deleting the assistant and changing
  who manages it are never available in chat.
- **Approve and Decline buttons on WhatsApp**, each tied to one specific action. Several actions
  can wait. A message that is not an answer no longer cancels anything.
- **A voice note can ask, but never approve.**
- **BREAKING (behaviour):** changing an automation from the owner chat now needs approval. Today it
  is applied immediately.

Not in this change: editing the prompt or settings (`manager-edits-assistant`), campaigns, bulk
email, Instagram posts, replying to customers, phone calls with the manager, one manager for
several assistants, and sending supervisor wakes or briefs to WhatsApp.

## Capabilities

### New Capabilities
- `owner-manager-whatsapp`: linking a phone, talking to the manager by text or voice note, and
  approving actions with buttons on WhatsApp.
- `owner-action-policy`: which manager actions run directly, which need approval, and which are
  never available in chat, on every surface.

### Modified Capabilities
- `owner-assistant-thread`: the "WhatsApp admin access is frozen" requirement is removed.
- `owner-calendar-tools`: calendar changes on WhatsApp are approved with the button, and another
  message leaves them waiting. This spec comes from `assistant-connects-google`, which must be
  archived first.

## Impact

- **Backend**: `BotAdminLinkService`; `AdminLinkAlerts`; `AccountSecurityNotifier`; `OwnerAgentService` (staging and dispatch);
  `AssistantProposalService`; `IngestIncomingWhatsappMessageService` (owner buttons, typed answers);
  `WabaWebhookController` (`button_reply` is not parsed today); `WhatsappGateway` (reply buttons);
  the owner prompt in `AnthropicOwnerAdminGateway`.
- **Frontend**: `AdminAccessCard.tsx` offers the link flow again, in en, es and va.
- **Database**: no migration. `pending_owner_actions` stops being written and is dropped later.
- **Docs**: the "frozen" notes in `CLAUDE.md`.
- **Cost**: none new. Owner turns and voice notes are already metered.
