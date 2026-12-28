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

## Part A decisions

- The catalogue is a closed set. Only contact rename is direct in Part A. Replacing memory can
  erase existing facts, so it requires approval. Key names also require approval. The card exposes
  the summary and keeps the execution payload on the server.
- Bind each action to the original owner thread. Recheck the stored bot, owner, channel and link
  verification time. A manager button continues to refer to its original assistant after a picker
  change, as in manager-own-number D6. A new verification of the same phone invalidates old work.
- Localize the full approval with the assistant language and always include its name. Reserve room
  for the delivery prefix by limiting the card text to 3,900 UTF-16 units. A media caption also
  has a 1,024-unit limit. Overflow ends the turn with the dashboard link and stages no such action.
- The fingerprint covers the thread binding, sending identities, effective plan, normalized fields
  in catalogue order, exact summary and target version. Use PostgreSQL row locks and `xmin` for
  conversations, and lock the bot and phone pair for existing contacts. Check the same snapshot at
  approval under the bot lock. Run local mutations there. Perform storage reads and external sends
  outside the lock and transaction. A failed send is terminal with an unknown outcome in the ledger.
- Bulk clear includes hidden customer conversations and their dependent records. Preserve owner
  threads, approvals and audit history. Recheck the locked customer set and deleted count in the
  same transaction. The typed-name rule covers bulk clear and assistant deletion. Only bulk clear
  is in the Part A catalogue. Type `/clear <exact assistant name>` for the sole pending proposal, then
  approve. Store the typed confirmation in the same thread using the existing message origin field.
  WhatsApp also checks display and provider timing. Confirmation expires after ten minutes.
- Read pages contain at most 20 rows, explicitly mark clipping and wrap data in an untrusted block.
  A dashboard read ends write access for that turn. A change after customer data needs a fresh
  owner request. Orders cover the dashboard's current-day manual orders and batch tally. Media
  lists archived attachment metadata. Resending uses the same customer's conversation and binds
  the attachment bytes to the proposal. Owner uploads remain in task 4.1.
- The endpoint manifest records the method, HTTP verb and route, including explicit exclusions
  and numbered Part B entries. Only implemented actions are discoverable.

## Part B decisions

- [Action inventory](actions.md) records the level, operation and ownership check for each entry.
  All new actions require approval. The endpoint manifest now uses only the four D8 classifications.
  Catalog attachment needs a trusted Meta selection. Batch decisions can trigger refunds and generated
  messages. Both stay in the dashboard, along with payment disconnects. Use Lab posts for publication
  and approved templates for announcements. Raw image URLs and dynamic feed broadcasts are excluded.
- Rebuild the change on approval. Fetch remote template and product lists before the bot lock. Verify
  the bot version and provider identifiers under the lock. Refuse shared catalogues and WABAs for
  product and template operations. Lock local targets by assistant and id and bind their PostgreSQL
  row versions. Claim an immediate Instagram publication before commit and call the scheduler's
  publish path after commit. A failed external effect has unknown outcome and no automatic retry.
  For background jobs, success means submission. The worker reports the eventual result.
- Campaigns show the rendered approved template, sender, exact recipients, count and time. An empty
  selection expands to all eligible customers. Repeat expansion at approval and pin the resulting
  ids even for recurring schedules. Check sender and recipient addresses again before immediate
  delivery. The standard sender still applies exclusions at delivery. Complex template edits and
  incomplete previews go to the dashboard. The card limit also applies to the whole recipient list.
- Create drafts without a number. Serialize the plan count for manager requests on the owner row.
  Use the same typed confirmation as bulk clear before deleting the active assistant. Record the
  decision inside the delete transaction. Deletion removes the thread and its history, so skip the
  usual follow-up there. Integration disconnect and IMAP disable use the controller's domain operations.
- Edit draft captions and hashtags while preserving slides. Cancel a schedule before changing its
  content. Show the account, published caption, time, and ordered pictures by template and short
  image fingerprint. Keep storage keys and signed URLs private. Reject ambiguous local times.
- Store only the latest upload per verified owner, assistant, thread and receiving line in process
  memory (64 MiB total). Reject files after one hour from provider time and sweep every 30 seconds.
  Restart or a change of instance requires resending. Verify metadata before streaming, then length,
  MIME type and file signature or UTF-8. Limit JPEG and PNG to 5 MiB and PDF and text to 10 MiB.
  Resolve `last_file` again at approval and bind the digest. No schema change is needed.

## Risks
- **Stolen phone** → approval does not stop the thief. Unlinking from the dashboard takes effect at once and
  cancels pending proposals; no secret, payment or login can be reached.
- **Wrong assistant** → the approval names the assistant when the account has more than one.
- **Mass messages** → the dashboard's consent, opt-out, template and plan rules apply unchanged.
