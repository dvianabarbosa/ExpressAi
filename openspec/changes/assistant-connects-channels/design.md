# Design

## Context

See proposal.md for why. What shapes the approach:

- The owner thread is opened (and created) by `OwnerThreadService.view`, a read that already
  writes. Unread is "assistant messages after `ownerReadAt`". Unprompted owner-thread posts go
  through `OwnerThreadMessenger.post(..., proactive = true)` with `MessageOrigin.PROACTIVE`.
- `messages` has no column that marks a message as carrying a card. `origin` means "why this bubble
  exists" and the activity journal counts by it.
- The owner thread timeline merges messages and proposals client-side (`OwnerThreadPanel`).
- The WhatsApp connect flow lives inside `app/dashboard/bots/[id]/page.tsx`: the preflight modal,
  the Facebook SDK, `FB.login` (needs a user gesture), and the Embedded Signup `message` listener.
  Instagram starts with `GET /api/instagram/connect/start` and a redirect.
- WhatsApp becomes CONNECTED in three services (`OnboardCoexistenceNumberService`,
  `AttachExistingWhatsappNumberService`, `CreateBotService` with a number); Instagram in
  `ConnectInstagramService`.
- `OwnerAgentToolkit.buildBotContext` names the WhatsApp number but not the connection state of
  Instagram, website chat or voice.

## Goals / Non-Goals

**Goals:**
- One connect flow per channel in the frontend, entered from three places (channel card, owner
  thread card, pet drop).
- Cards that can never disagree with the channel's real state.
- The greeting and the move-in line cost nothing and are posted exactly once.

**Non-Goals:**
- No server-side "connection request" entity: the server learns about a connection only when the
  provider flow completes, as today.
- No change to the Embedded Signup or Instagram OAuth flows themselves.

## Decisions

### D1. A card is a nullable `messages.action_card`, its state is derived
V130 adds `messages.action_card varchar(32) null`, values `CONNECT_WHATSAPP` / `CONNECT_INSTAGRAM`
(domain enum `ActionCard`), set only on assistant messages of owner threads. The owner-thread
response carries it per message; the panel draws the card and decides "Connect" vs "Done" from the
bot's channel state already on the page.
- *Alternative: reuse `origin`.* Rejected: origin feeds activity counts and has a different meaning.
- *Alternative: a cards table with its own status (like proposals).* Rejected: a stored status can
  go stale when the owner connects from the channel card, disconnects, or reconnects; nothing
  executes server-side on a click, so there is nothing to record.
- *Alternative: markers in the message text.* Rejected: the agent could forge them, and the text
  reaches the model.

### D2. The greeting is posted by `view`, guarded by a compare-and-set
When `view` opens a thread with no messages for a bot with no connected channel, it claims
`conversations.owner_greeted_at` (V130, `UPDATE ... WHERE owner_greeted_at IS NULL`) and only the
winner posts the greeting (PROACTIVE, `action_card = CONNECT_WHATSAPP`) and advances
`ownerReadAt` to it, so it is never unread. The text is fixed per language (en/es/va, the bot's
language) and names the bot.
- *Alternative: post at bot creation.* Rejected: assistants that already exist with no channel and
  an empty thread would never be greeted, and the spec creates the thread on first open.
- *Alternative: render the greeting client-side only.* Rejected in exploration: the agent would
  not see it in its history, so "yes, do it" would have no context.
- Two tabs opening at once: the CAS makes one greeting. A reset does not clear `owner_greeted_at`.

### D3. Default mode comes from the bot response
`BotResponse` gains `ownerThreadStarted` (the owner thread has a message other than the greeting).
`AssistantPanel` opens on the owner thread when no channel is connected and
`ownerThreadStarted` is false; `?chat=` still wins. The greeting's "Try me as a customer" button
switches the panel mode client-side.

### D4. The agent offers, it never connects
`buildBotContext` adds one `channels:` line (whatsapp connected/not, instagram connected/not,
website chat set up/not, voice calls on/off). A new ungated owner tool
`offer_channel_connection(channel: whatsapp|instagram)` attaches the card to the agent's reply
(the reply message stored for that turn carries `action_card`); for an already connected channel it
returns an error string telling the model it is connected, so no card is posted. Not offered to the
background-task toolset (`Mode.TASK`): a task reports, it does not post cards. The prompt rule:
only the `channels:` line is evidence of a connection.
- *Alternative: make it a proposal.* Rejected: Approve cannot run anything server-side, the owner
  must still do Meta's popup.

### D5. Frontend: connect hooks, one entry point
Extract `useWhatsappConnect(botId)` (SDK load, preflight state, `launchSignup`, the Embedded Signup
listener, result handling) and `useInstagramConnect(botId)` from `page.tsx`, exposed through a small
context on the assistant page so `OwnerThreadPanel` cards and the drop handler call the same
`start()`. Every entry point opens the preflight modal first for WhatsApp, so `FB.login` is always
called from the modal's own click and popup blocking does not depend on how the flow was entered.

### D6. Drag uses pointer events
The header pet becomes a drag source built on pointer events (mouse and touch, a visible drag
ghost, drop zones highlighted with the Signal accent, not the pet colour). Drop zones are the
WhatsApp and Instagram channel cards while not connected; a drop elsewhere or on a connected card
is a no-op. Under `prefers-reduced-motion` the ghost does not animate back. The Connect buttons stay
the keyboard and tap path; the pet is not focusable as a drag source (nothing to do with it from a
keyboard that the buttons do not already do).
- *Alternative: HTML5 drag and drop.* Rejected: no touch support on mobile browsers.

### D7. One `announceChannel` helper for the move-in line
A small application service `AnnounceChannelService.announce(bot, Channel)` opens the owner thread
and posts the fixed line (PROACTIVE, no card) through `OwnerThreadMessenger.post`. Called after the
successful save in the three WhatsApp attach paths and in `ConnectInstagramService`. It catches and
logs (ids only) any failure: a connection never fails because the announcement did.

## Risks / Trade-offs

- [`view` writes the greeting on a GET] → it already creates the thread there; the CAS keeps it
  idempotent, and it posts nothing for a bot with a channel.
- [The model ignores the tool and writes "click Connect below" with no card] → the prompt names the
  tool; the greeting card and the page's channel cards remain as fallbacks.
- [`page.tsx` refactor breaks the existing WhatsApp connect] → the hook is a move, not a rewrite;
  walk through a real Embedded Signup in a test account before deploy.
- [Owner disconnects and reconnects repeatedly] → each successful connect posts one move-in line;
  acceptable, it is a real event.
- [Drag on small screens collides with scrolling] → drag starts only after a long-press on touch;
  the button path is always there.

## Migration Plan

V130 adds two nullable columns (`messages.action_card`, `conversations.owner_greeted_at`); no
backfill. Existing threads with messages are never greeted. Deploy with the usual home-server
script; rollback is the previous tag (the columns are ignored by the old code).

## Open Questions

- Exact greeting and move-in copy in en/es/va (wording only, settled during implementation).
