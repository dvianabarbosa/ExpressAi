# Proposal

## Why

An owner manages an assistant from WhatsApp by writing to that assistant's own number. This is
confusing (it is the number their customers write to), needs one link per assistant, does not work
before WhatsApp is connected, and is impossible when the owner's only WhatsApp is the assistant's.

ExpressAi should have one contact of its own that every owner saves, and that manages only the
business of the account the phone is linked to.

## What Changes

- **One manager number per instance**, set by the operator. When it is not set, nothing changes.
- **A phone is linked to an account**, not to an assistant: one code, one emailed confirmation, and
  all the account's assistants are reachable.
- **Choosing an assistant.** An account with one assistant never sees a choice. With several, the
  manager asks once, remembers, and names the assistant on every reply and approval.
- **Unknown phones** get a fixed text on how to link. No model call, no account data.
- **Works before WhatsApp is connected** to the assistant.
- **Alerts, reminders and reports** for a linked account come from the manager number.
- Existing per-assistant links keep working. Where the manager number is set, no new ones are offered.

Not in this change: several phones per account, one question across several assistants, connecting
channels or creating an assistant from the chat, campaigns, submitting templates to Meta, supervisor
wakes and briefs on WhatsApp (they stay on the dashboard).

## Capabilities

### New Capabilities
- `manager-number`: the instance's manager number, linking a phone to an account, choosing the
  assistant, and what an unknown phone gets.

### Modified Capabilities
- `owner-manager-whatsapp`: which surface new links use. This spec comes from
  `owner-manager-on-whatsapp`, which must be archived first.

## Impact

- **Backend**: webhook routing, a new inbound service, owner thread delivery, proposals, alerts,
  reminders, background tasks, email-reply notices, web chat forwards.
- **Frontend**: a card on the account page and in the assistant's Integrations tab, confirmation page.
- **Database**: migration V4, two tables. No existing table changes.
- **Configuration**: `MANAGER_WHATSAPP_PHONE_NUMBER_ID`, `MANAGER_WHATSAPP_NUMBER`, and optional
  `MANAGER_WHATSAPP_WABA_ID` and `MANAGER_WHATSAPP_ASSISTANT_ID`.
- **Operator**: a phone number registered in the same Meta app as the instance.
