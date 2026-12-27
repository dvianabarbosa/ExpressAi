# Design

## Context

- Owner turns, approvals and tools already work per `(bot, conversation)` and are reused unchanged.
- `conversations` is unique on `(bot_id, whatsapp_jid)`. The owner's phone may already have a thread
  with the assistant on the assistant's number, so the manager thread needs its own address.
- `OwnerThreadDelivery` sends from `bot.whatsappPhoneNumberId()`, and "is this the live owner" is
  answered from `bots.admin_phone` in several places.
- Meta's 24-hour window belongs to the pair (manager number, phone), not to one assistant's thread.
- One access token serves every number of the instance.

## Decisions

### D1. Configuration switches it on
`MANAGER_WHATSAPP_PHONE_NUMBER_ID` (Meta id) and `MANAGER_WHATSAPP_NUMBER` (digits for `wa.me`). Both
set = on. One set = startup fails with a clear message. With both empty, new links use the per-assistant flow. Replay protection remains active.
No assistant may be connected to the manager's phone number id, except the one named in
`MANAGER_WHATSAPP_ASSISTANT_ID` (D10); every connect path refuses it.

### D2. The link belongs to the account
`account_manager_links(user_id PK, phone_id, phone UNIQUE, verified_at, last_inbound_at, active_bot_id,
held_text, held_at)`; user delete cascades, bot delete sets `active_bot_id` to null. One phone per
account and one account per phone. The account of a message is found only by its sender's phone,
and `bot.ownerId() == link.userId()` is checked again for every turn, button and delivery.

### D3. A longer code
At the shared number the code alone must identify the account, so six digits would be guessable
across all accounts. The code is 10 characters from an unambiguous 32-letter alphabet (50 bits), shown
`XXXXX-XXXXX`, stored hashed, valid 10 minutes, single use. It is accepted in any case, with or without
the dash, and inside the prefilled sentence. Ten misses in an hour lock a phone for that hour.

The confirmation is the same as today: an emailed one-time link to the login address, 15 minutes,
showing the masked phone. Linking and unlinking are announced by email as today.

A phone linked to another account cannot start a new link: it is told to send `/unlink` first. This
also stops a stranger's code from silently moving an owner's phone. Unlike per-assistant links, the
phone may be an assistant's own number, because the chat is with the manager's number.

### D4. Own channel and address
`ConversationChannel.MANAGER`, address `<digits>@manager`, kind `OWNER_ADMIN`, one thread per assistant.
A new channel makes every `channel == WHATSAPP` customer path exclude it by default. It is hidden from
the inbox, metrics, contacts and API sends exactly like DASHBOARD. `OwnerThreadDelivery` maps it to
the manager's phone number id and `<digits>@s.whatsapp.net`. No other class builds that address.

### D5. One place decides where owner messages go
`OwnerLines.live(bot)`: a per-assistant phone that is still linked wins for its assistant; otherwise the
account's manager thread, created if missing. Alerts, email-reply notices, web chat forwards and
background reports use it. The service window of a manager thread is `link.last_inbound_at`.
Per-assistant links to the SAME phone are removed when the account link is confirmed, so nobody has two
admin lines. Links to another phone (an employee's) stay.

### D6. Choosing the assistant
One assistant: always it. Several: `active_bot_id` if still owned; otherwise a WhatsApp list
(`MANAGER_BOT:<id>`; ten rows at most, so nine plus "More"). The text that triggered the list is held for
10 minutes and answered after the choice. A voice note is not transcribed before a choice; the owner is
asked to send it again. `/bots` always shows the list, and a message that is exactly another assistant's
name switches to it. The model has `show_assistant_picker` (DIRECT, this channel only), which sends the
list; the model never switches. With several assistants every message starts with the assistant's name
in bold, approvals included.

A tapped approval belongs to its proposal's assistant, whichever is active.

### D7. Commands
`/bots`, `/reset` (active assistant's thread), `/unlink`. Fixed replies, no model, also accepted in Spanish
(`/asistentes`, `/desvincular`).

### D8. Unknown phones
A fixed text with the dashboard address, at most once an hour per phone. Nothing is stored, no media is
downloaded, nothing is transcribed and no model is called.

### D9. Templates
Outside the window, the approved alert or reminder template is used if it exists on
`MANAGER_WHATSAPP_WABA_ID`. The app never submits one there: the operator does. Without it, messages wait
for the owner's next message, as today.

### D10. One assistant may share the number
The operator's contact number is usually taken already, by the assistant that answers people from the
website. `MANAGER_WHATSAPP_ASSISTANT_ID` lets that one assistant keep it. The sender decides: a linked
phone always reaches the manager; a message holding something shaped like a code starts linking; all
the rest takes the assistant's normal path untouched, including deduplication, relay and voice. Codes
always contain a letter and a digit, so words and phone numbers are not mistaken for one. D8 then
applies only to codes. Copies of messages typed in the WhatsApp Business app, and imported history, are
skipped for linked phones, so an owner's chat never enters the assistant's inbox.
- *Alternative: a second number.* Still possible, by leaving the setting empty.

### D11. A private message stays private after the link ends
Meta can redeliver a message, and replays up to six months of history when a number is connected again.
The routing of each manager message (a hash of its id) and the period of each past link are kept, so a
later replay never reaches the sharing assistant, its relay or its inbox. Both outlive the link and the
account and are deleted after one year. A failed message is retried five times, thirty seconds apart, in
memory. Every action checks that the same link is still verified just before it runs.

The registry retains each manager phone ID and digits. Signed webhook entries and the sharing
assistant supply the WABA used by the subscription repair job. A disconnect preserves a possible
manager subscription while its identity is unresolved. The optional WABA setting still selects
templates. Codes, links, intervals and route hashes belong to their original phone ID. Every
assistant drops the manager as a counterpart before dispatch. Shared self-echoes use the existing
control handler even if the assistant has yet to learn its own digits.

### D12. Claims, retries and external effects
History records privacy without claiming a live inbound. The first live claim snapshots the selected
or sole assistant, generation and preceding inbound time. Routes carry no message text. Window
preparation commits before the account-wide notification scan, which has its own completion marker.
The scan can resume after interruption using the individual notification claims. Selection and
enqueue of a held question commit together. Hold at most 4096 characters including separators for
ten minutes from the first message. Reject a whole addition that would overflow and tell the owner.

A database effect completes the route in the same transaction. Deferred sends and voice work
claim completion immediately before starting. Until then a redelivery can reconstruct the work.
After that point an uncertain effect stays claimed. A crash after admission can lose an effect.
A confirmation email uses a committed token reservation. Mail failure restores the original code
and expiry only if the reservation still belongs to that token.

### D13. Authority and delivery
Typed decisions require the provider time, a unique current proposal, the physical chat's latest
display and five seconds of reading time per message. Allow at most five seconds of delivery delay.
Missing, future, stale, reordered or retried decisions redisplay the buttons. The bot lock serializes
a fresh check of the phone and verification instant with admission to EXECUTING. An admitted action
can finish after unlink. Remote reads and sends run outside the transaction. Direct calendar writes
recheck after token resolution. Task insertion joins the lock transaction and submits after commit.

Transcription reloads the same generation under lock and appends to the current thread. Employee
delivery verifies the employee generation at admission. Owner bursts keep the unanswered tail
and bound proactive context separately. Reminder rows retain their audience. V4 conservatively
classifies existing reminders on owner threads as owner work. Text-only templates reject media
headers. A report's accepted ID hash and offset commit together. Failure after acceptance keeps
the claim for manual inspection. The dashboard greeting claim sets the read marker.

## Risks / Trade-offs

- **[Risk] A shared number that is also in the WhatsApp Business app shows every manager chat on that
  phone**, with customers' data of other businesses. → Documented for operators; a number used only
  through the API avoids it.

- **[Risk] Routing one account's data to another phone.** → D2: identity from the phone only, ownership
  checked at every step, and tests with two accounts for each path.
- **[Risk] The manager number is blocked or paused by Meta.** → The dashboard thread keeps working.
- **[Risk] Meta restricts general-purpose assistants.** → The prompt stays limited to the business.
- **[Trade-off] An owner moving over stops getting out-of-window alerts until the operator has the
  template approved on the manager's WABA.** Documented for operators.

## Migration Plan

1. Deploy with the settings empty: V4 runs, nothing else changes.
2. Register the number, set the settings, link one ExpressAi-owned account, test.
3. Rollback: empty the settings. An older version cannot read `MANAGER` threads: before
   redeploying one, delete them (`DELETE FROM conversations WHERE channel = 'MANAGER'`).
   Also run `DELETE FROM account_manager_links`: while a link remains, that owner's messages to the
   shared number stay private and get no answer.
4. The same number registered again gets a new Meta phone id. Change the setting and restart: links
   and their protection move to the new id at startup.
