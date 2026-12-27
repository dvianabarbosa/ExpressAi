# Design

## D1. One catalogue of actions
`DashboardActions` lists every action: name, area, arguments, risk, summary and the use case it calls. The
model gets three tools instead of about seventy: `dashboard_actions(area)` returns the actions and their
arguments, `dashboard_read(action, args)` runs a read, `dashboard_change(action, args)` stages or runs a
change. Existing tools stay as they are, and an action that one of them covers is not duplicated.

## D2. The dashboard's own use cases, the linked owner's identity
Each action calls the inbound use case its controller calls, so validation, plan limits and side effects are
the same. `UserId` and `BotId` always come from the resolved owner thread, never from arguments; an argument
named like either is refused. Use cases that take only a conversation, order or post id get an extra check
that it belongs to the active assistant, because the account check alone would allow a sibling assistant.
Admin-only endpoints (`/api/admin/**`, demo requests) are never listed.

## D3. Three levels, fixed in code
- **Read**: runs at once. Output is bounded, and text written by customers is marked as untrusted data.
- **Direct**: private and reversible, with no message to anyone: rename a contact, edit customer memory.
- **Approval**: everything else, including every message, publication, deletion, setting and price. The
  existing Approve / Decline proposal shows the exact text, target, recipient count and values. Deleting an
  assistant, or all conversations, also requires typing the assistant's name.

The model cannot choose or lower a level. An unknown action or argument is refused.

## D4. One proposal kind
`DASHBOARD_ACTION` stores the action name, the normalised arguments and a fingerprint of what the owner was
shown. Before running, ownership, plan and fingerprint are checked again; if the target changed, the proposal
fails and says so. The existing compare-and-set keeps a double tap from running it twice. A failure after an
external call reports that the outcome is unknown and is never retried automatically.

## D5. Only the owner can ask
The tools exist only in the owner agent's CHAT mode. They are absent from customer agents, supervisor wakes,
briefs, background tasks and delegated reads. Customer text read during a turn is data and cannot start an
action; the approval is the last barrier.

## D6. Photos and documents
On an owner thread, an image or document is downloaded with the number it arrived on, checked against the
dashboard's type and size limits, and kept for one hour under the owner thread's id. An action refers to it
as `last_file`; another thread can never resolve it. Voice notes keep working as they do.

## D7. What stays a link
Google, Meta, Instagram and Stripe sign-ins, mailbox passwords, API keys, webhook secrets, payment and plan
checkout, login password and the manager phone link. A secret typed or shown in WhatsApp stays in the chat
history, and sign-ins need a browser. `dashboard_link(area)` returns the exact page. Listing keys by name,
revoking one and disconnecting a channel are normal approved actions.

## D8. Coverage test
A test walks every mapped controller method outside login, webhooks, internal and public API paths. Each must
be an action, covered by an existing tool, a link, or excluded with a reason.

## Risks
- **Stolen phone** → approval does not stop the thief. Unlinking from the dashboard takes effect at once and
  cancels pending proposals; no secret, payment or login can be reached.
- **Wrong assistant** → the approval names the assistant when the account has more than one.
- **Mass messages** → the dashboard's consent, opt-out, template and plan rules apply unchanged.
