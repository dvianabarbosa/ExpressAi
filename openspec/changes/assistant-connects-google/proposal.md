# Proposal

## Why

The assistant can already book on the owner's Google Calendar and send from their Gmail, but
connecting either one means finding two separate cards in Settings → Integrations, going through
two Google consent screens, and landing back in Settings. The assistant-first dashboard made
WhatsApp and Instagram feel like the assistant moving in; Calendar and Gmail should feel like the
assistant gaining abilities, connected just as easily. Separately, the owner agent can create
calendar events but cannot read the calendar, so "what do I have tomorrow?" has no answer.

This is phase 1 of two. It uses only Google's *sensitive* scopes (`calendar`, `gmail.send`), which
need app verification but no security assessment. Reading Gmail through Google is phase 2,
`gmail-read-access`, which waits on Google's restricted-scope review.

## What Changes

- **One tap, one consent, both connected.** A single "Connect Google" action asks Google for
  `calendar` and `gmail.send` in one consent screen, with the owner's login email pre-selected,
  and connects Google Calendar and Gmail together.
- **Only what Google granted.** Google lets the owner untick a scope; the platform connects only
  the integrations whose scope was actually granted and says so.
- **Back where they started.** The owner returns to the page that started the connection (the
  assistant page or Settings), not always to Settings.
- **Calendar and Gmail on the assistant page.** A "What I can do" group next to the channel cards
  shows Calendar and Gmail with their live state and the same Connect action. They are not
  channels: no conversations, no channel chips, no change to `customer-channels`.
- **The assistant offers it.** The owner agent sees which tools are connected and can post a
  "Connect Google" card in the owner thread. The owner can also drag the pet onto the Google card.
  Like channel cards, the card stores no state and the agent never connects anything itself.
- **The move-in line.** After a successful connection the assistant posts one fixed line naming
  what it can now do, with no model call.
- **Existing mailbox wins.** For an assistant that already sends through an Email account (IMAP)
  or SMTP, the Google action connects Calendar only and Gmail shows the existing mailbox as the
  sender.
- **The owner agent reads and changes the calendar.** New owner tools list events for a day or a
  range, and update or cancel an event. Update and cancel need the owner's confirmation (Approve card, or YES on WhatsApp) like other
  actions that can reach other people.

Not in this change: reading Gmail through Google (phase 2), drafts, the calendar picker outside
Settings, disconnecting from the assistant page, any Google Workspace product beyond Calendar and
Gmail, and MCP: every Google call stays in the backend's own adapters.

## Capabilities

### New Capabilities
- `google-account-connection`: how an owner connects their Google account to an assistant. The
  single combined consent, partial grants, the return page, the "What I can do" cards and their
  live state, the owner-thread card and the agent's offer, dragging the pet, the move-in line,
  and precedence over an existing mailbox.
- `owner-calendar-tools`: what the owner agent can do with the connected calendar: read events,
  create, update and cancel, and which of those need the owner's confirmation.

### Modified Capabilities
- None. Calendar and Gmail are tools, not customer channels; `customer-channels` and
  `owner-assistant-thread` are unchanged.

## Impact

- **Frontend**:
  - `app/dashboard/bots/[id]/page.tsx`: a "What I can do" group with the Google card, a drop
    target for the pet.
  - New `useGoogleConnect(botId)` hook, used by the page card, the owner-thread card, the drop
    handler and the Settings → Integrations cards.
  - `OwnerThreadPanel.tsx`: draws the `CONNECT_GOOGLE` card.
  - `app/api/google/authorize/route.ts`: passes the combined type and the return target.
  - `lib/translations.ts`: card, group and move-in copy in en, es and va.
- **Backend**:
  - `GoogleOAuthClientImpl`: combined scope set, `login_hint` (no `include_granted_scopes`); reads the
    granted `scope` from the token response.
  - `GoogleOAuthController`: return target in `state`; fills one or both integration rows; posts
    the move-in line.
  - `ActionCard`: `CONNECT_GOOGLE`. The owner agent's offer tool accepts `google`.
  - `OwnerAgentToolkit.buildBotContext`: a `tools:` line.
  - `AnnounceChannelService`: keyed by a wider connection type than `ConversationChannel`.
  - `AnthropicOwnerAdminGateway` and the owner dispatcher: `list_calendar_events`,
    `update_calendar_event`, `cancel_calendar_event`; `CalendarGateway` gains update and cancel.
- **Google Cloud**: the OAuth consent screen must list `calendar` and `gmail.send`, and the app
  should be verified for them; otherwise every owner sees Google's unverified-app warning.
- **Cost**: no model calls for the connection, cards or move-in line. Calendar reads happen inside
  ordinary metered owner turns.
