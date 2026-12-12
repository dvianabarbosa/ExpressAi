# Design

## Context

See proposal.md for why; specs for the required behaviour. What shapes the approach:

- Google OAuth today: `GET /api/google/authorize?botId&type` (Next proxies to the backend's
  `GoogleOAuthController`), one scope per `IntegrationType` (`GOOGLE_CALENDAR` → `calendar`,
  `GMAIL` → `gmail.send`), `access_type=offline`, `prompt=consent`. The callback exchanges the code,
  upserts ONE `integrations` row for `claims.type` and always redirects to
  `/dashboard/bots/{id}/settings`. `TokenResponse` / `OAuthTokens` ignore the granted `scope`.
- Disconnect never revokes the grant at Google, so two rows sharing one grant can be disconnected
  independently without breaking each other.
- Tokens go through `SecretCipher` in the integration adapter (credential-storage spec).
- `BotEmailSender`: an IMAP-enabled Email account wins over Gmail OAuth; SMTP is also a transport.
- `assistant-connects-channels` (in flight) introduced `ActionCard`, the owner-thread card
  rendering, `offer_channel_connection`, the `channels:` context line, `AnnounceChannelService`
  (keyed by `ConversationChannel`), the pet drag source and the `useXConnect` hook pattern.
  **This change builds on it and must start after it is archived.**
- The owner agent has `create_calendar_event` (ungated). `CalendarGateway` has `listEvents(token,
  calendarId, date)`, `createEvent`, `listCalendars`; no update or delete.
- Confirmed owner actions: on the dashboard owner thread they are `assistant_proposals`
  (`AssistantProposal.Kind`, staged by `ProposalDrafts`, Approve/Decline, 7-day expiry); on a
  linked WhatsApp thread they are `pending_owner_actions` rows (tool string + args) settled by YES
  through `ExecuteOwnerActionUseCase`. Both log to `owner_action_log`. `send_email` /
  `reply_email` already go both ways depending on the thread's channel.

## Goals / Non-Goals

**Goals:**
- One Google round trip connects whatever the owner granted, from any entry point.
- Calendar and Gmail stay integrations in the data model; nothing about them becomes a
  `ConversationChannel`.
- Phase 2 (`gmail-read-access`) can add Gmail read scopes to the same flow without reworking it.

**Non-Goals:**
- No MCP and no Google client library change: the existing REST adapters stay.
- No change to the customer-side `check_calendar` / booking mirror.

## Decisions

### D1. A combined connect type, two integration rows
Add a connect target `GOOGLE` (not an `IntegrationType`, so nothing persists it) accepted by
`/api/google/authorize`. It requests `calendar gmail.send` with `prompt=consent` and
`login_hint=<owner login email>`, and deliberately **without** `include_granted_scopes` (see D2).
The per-type values `GOOGLE_CALENDAR` / `GMAIL` request the same combined scopes, so Settings and
the page share one consent screen (spec "One Google connection flow"), but they also name what the
consent is FOR: Settings' Calendar button sends `GOOGLE_CALENDAR`, its Email card's Gmail button
sends `GMAIL`, and the assistant page, owner-thread card and pet drop send `GOOGLE`.
On callback, one code exchange yields one token set. For each granted scope the callback writes
its row (`GOOGLE_CALENDAR`, `GMAIL`) with the same tokens via `Integration.connect` **only when
that row is not connected yet, or the target names it** (spec "A working connection is replaced
only from its own button"). The owner can pick another Google account on Google's screen, so a
working Gmail or Calendar must never be re-pointed as a side effect of connecting the other one.
When the Calendar row is rewritten while it holds a chosen calendar, the callback re-reads
`listCalendars` with the new token and keeps the choice only if that calendar is still listed and
writable; otherwise it falls back to `primary` (an unreadable list keeps the choice).
- *Alternative: one `GOOGLE` integration row with a scopes list.* Rejected for phase 1: every
  calendar and Gmail reader resolves by `findByBotIdAndType`, and `calendarIdOf(Integration)` hangs
  off the calendar row; one row would touch every reader for no owner-visible gain.
- *Alternative: two consents in sequence.* Rejected: that is today's friction.
- Refresh: both rows refresh independently with the same refresh token; Google does not rotate
  refresh tokens on use, so neither invalidates the other.

### D2. Granted scopes are read from the token response
`TokenResponse` gains `scope`; `OAuthTokens` carries the granted set to the callback. A scope not
granted leaves that row untouched (an existing connection is never disconnected by a narrower
re-consent). `include_granted_scopes` is NOT sent: with it Google answers with the union of every
scope the account ever granted the app (another assistant's Gmail included), and the callback
would read a permission the owner did not give on this screen as given. `prompt=consent` makes
Google list every requested scope again. Phase 2 persists the set; phase 1 only uses it to decide
which rows to write.

### D3. Mailbox precedence decided at the callback and on the card
When the bot already has an `SMTP` integration (a plain SMTP server or an Email account with
IMAP enabled; both are that one `IntegrationType`), the callback does not write
the `GMAIL` row even if `gmail.send` was granted, and the card shows the existing mailbox. The
consent screen still lists Gmail sending (one consent for everyone keeps the flow identical);
this is the accepted cost. Decided as the default during exploration (option a).

### D4. Return target in `state`
`state` gains `returnTo: ASSISTANT | SETTINGS` (enum, default `SETTINGS`). The callback maps it to
`/dashboard/bots/{id}` or `/dashboard/bots/{id}/settings` and appends `?google=connected|partial|
cancelled` so the page can show which tools were connected. A Google `error` (cancel) now returns
to that page too instead of `/dashboard`, when the state decodes and the bot belongs to the caller.

### D5. One card, one offer tool, one context line
- `ActionCard.CONNECT_GOOGLE`. The panel derives its state from the bot's integrations already on
  the page (`calendarConnected`, `gmailConnected`, `emailSender`).
- `offer_channel_connection` is renamed `offer_connection` with targets
  `whatsapp | instagram | google`; for `google` it refuses when Calendar is connected and Gmail is
  either connected or superseded by a mailbox. Chat mode only, never `Mode.TASK`.
- `buildBotContext` adds `tools: google calendar connected|not connected; email sending via
  gmail|<mailbox>|not set up`. The prompt rule "only the context is evidence of a connection"
  extends to it.
- *Alternative: two cards (Calendar, Gmail).* Rejected: one consent connects both, so two cards
  would start the same flow and confuse the owner.

### D6. Move-in line keyed by a wider type
`AnnounceChannelService.announce` takes a new domain enum `Connection { WHATSAPP, INSTAGRAM,
GOOGLE_CALENDAR, GMAIL }` and a set of them, so one Google connect posts one line naming both or
one. `OwnerThreadCopy.movedIn` gets the Google variants in en/es/va. The existing callers map
their `ConversationChannel` to `Connection`. `ConversationChannel` is not touched.

### D7. Frontend: `useGoogleConnect`
`useGoogleConnect(botId, returnTo)` builds the authorize URL and does a full-page redirect (same
shape as `useInstagramConnect`). Used by the "What I can do" card, the owner-thread card, the pet
drop target, and both Settings integration cards. The page reads `?google=` once to show a notice
and then removes it from the URL.

### D8. Owner calendar tools
- `CalendarGateway.listEvents(token, calendarId, from, to, max)` (range, `singleEvents=true`,
  `orderBy=startTime`, `maxResults` 50, range ≤ 31 days), plus `updateEvent` and `deleteEvent`
  (`sendUpdates=all`, so attendees are told, which is why these are gated).
- `list_calendar_events` (ungated read) returns events with an opaque `[ref]` per event, like
  `search_email`; `update_calendar_event(ref, …)` and `cancel_calendar_event(ref)` are confirmed
  exactly like `send_email`: new `AssistantProposal.Kind` values `UPDATE_CALENDAR_EVENT` /
  `CANCEL_CALENDAR_EVENT` on the dashboard thread, a `pending_owner_actions` row with the same
  tool names on a WhatsApp thread. The ref is resolved to the Google event id at staging time and
  the id travels in the proposal / action args, so executing does not depend on the turn's refs.
  A ref resolves only to an event a read in this thread returned (spec "acts only on events it
  has read").
- Zone: the business clock (`bot.zone()` chain) as for every owner-agent time surface.
- Token refresh through `GoogleAccessTokens`; calendar id through `calendarIdOf`.

## Risks / Trade-offs

- [App not verified for `calendar` + `gmail.send`] → every owner sees Google's unverified-app
  screen, and in Testing status refresh tokens expire after 7 days. Mitigation: a task to check
  and, if needed, submit verification before announcing the feature; it does not block building.
- [Combined consent asks for Gmail sending from owners who only wanted Calendar] → Google's
  granular checkboxes let them untick it; D2 respects that.
- [Existing GMAIL / GOOGLE_CALENDAR connections were granted one scope] → they keep working;
  the card shows the missing one as Connect, and a consent from it fills only that row (D1).
- [Renaming `offer_channel_connection`] → model sees the new name from the next turn; no stored
  state refers to the tool name.
- [`sendUpdates=all` emails attendees on an approval given too quickly] → the proposal summary
  names the attendees that will be notified.

## Migration Plan

No schema change in phase 1 (`action_card` is a varchar; the new value needs no migration).
Before deploy: add the combined scopes to the Google Cloud consent screen. Deploy with the
home-server script; rollback is the previous tag (rows written with shared tokens stay valid for
the old code, which reads them per type).

## Open Questions

- The app's current Google verification and publishing status (check in Google Cloud Console);
  affects launch timing, not the design.
- Exact card, group ("What I can do") and move-in copy in en/es/va.
