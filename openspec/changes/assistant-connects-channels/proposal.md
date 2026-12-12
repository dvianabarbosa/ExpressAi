# Proposal

## Why

A new owner builds an assistant and then faces a page of setup cards: connecting WhatsApp is a
form they have to find, not something their assistant helps them do. The owner thread exists
from day one, but it is empty and waits for the owner to speak, and the agent behind it does not
even know which channels are connected. This is the first half of presenting the assistant as
someone who works for the owner: the assistant introduces itself and gets itself onto WhatsApp.
The second half (a "desk" view of what the assistant supervises, richer pet states, the
supervisor turned on) is a later, separate change.

## What Changes

- **The assistant speaks first.** When an assistant has no channel connected and its owner thread
  has no messages, opening the assistant page shows the owner thread (not the test chat), and the
  assistant has already posted a fixed greeting: who it is, plus a way to try it as a customer and
  a card to put it on WhatsApp. The greeting is a real stored message, posted once, with no model
  call, and it does not count as unread.
- **New: connect cards in the owner thread.** A message from the assistant can carry a card that
  starts connecting WhatsApp or Instagram. The card keeps no state of its own: it reads the
  channel's live state and shows "Connect" or "Done". Only the owner can finish a connection
  (Meta's popup needs their own Facebook or Instagram login), so the card hands the job over; it
  is neither a lever nor a proposal.
- **New: the owner can ask.** The owner agent sees which channels are connected and gets an
  `offer_channel_connection` tool that posts a connect card for WhatsApp or Instagram. It can
  only offer; it learns that a channel is connected from that state, never from its own words.
- **New: drag the pet onto a channel.** On the assistant page the owner can drag the assistant's
  pet onto the WhatsApp or Instagram channel card to start connecting it. Dragging is an extra:
  every drag has a single-tap equivalent (the card's existing Connect button), and it works with
  touch.
- **One connect flow.** The card, the drag and the existing Connect buttons all open the same
  flow: the WhatsApp preflight then Meta's Embedded Signup, or Instagram's OAuth start.
- **New: the move-in line.** When WhatsApp or Instagram becomes connected, the assistant posts a
  fixed line to the owner thread saying it now works on that channel, with no model call.

Not in this change: website chat and voice calls through the assistant (website chat needs a key
and a snippet pasted on the owner's site; calls are an on/off switch that fits a proposal);
disconnecting by drag; dragging across assistants; the desk layout; pet animation states beyond
the existing float, blink and a wave on the greeting; turning the supervisor on.

## Capabilities

### New Capabilities
- `assistant-channel-connection`: how an owner connects a channel through their assistant. The
  connect card, the agent's offer, dragging the pet onto a channel with its tap equivalent, the
  single connect flow they share, the card's state read from the channel, the move-in line, and
  which channels this covers.

### Modified Capabilities
- `owner-assistant-thread`: the assistant greets a new owner first (stored greeting, not unread,
  posted once), and the assistant page opens on the owner thread for an assistant with no channel
  and an empty thread.

## Impact

- **Frontend**:
  - `app/dashboard/bots/[id]/page.tsx`: the WhatsApp connect state (`launchSignup`,
    `showPreflight`, the Facebook SDK and Embedded Signup listener) and the Instagram connect start
    move into shared hooks; the channel cards become drop targets.
  - `AssistantPanel.tsx`: the default mode rule.
  - `OwnerThreadPanel.tsx`: draws connect cards in the timeline.
  - The pet in the page header becomes draggable.
  - `lib/translations.ts`: greeting, card and move-in copy in en, es and va.
- **Backend**:
  - Migration V130: nullable `messages.action_card`.
  - `OwnerThreadService`: posts the greeting once when the thread is empty and no channel is
    connected, and keeps it out of unread.
  - `OwnerAgentToolkit.buildBotContext`: a `channels:` line. `AnthropicOwnerAdminGateway` and the
    owner dispatcher: the `offer_channel_connection` tool.
  - `OnboardCoexistenceNumberService` and `ConnectInstagramService`: post the move-in line on
    success through `OwnerThreadMessenger`.
  - The owner-thread response carries each message's card.
- **Cost**: none for the greeting, cards and move-in line. Owner turns that lead to an offer are
  ordinary metered owner turns.
