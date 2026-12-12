# Tasks

## 1. Google consent: combined scopes, granted set, return target

- [x] 1.1 `GoogleOAuthClientImpl`: accept the connect target `GOOGLE` (and keep `GOOGLE_CALENDAR` / `GMAIL` as aliases that request the same combined set `calendar gmail.send`), add `include_granted_scopes=true` and an optional `login_hint`; verify `GoogleOAuthClientImplTest` asserts the scope string, `include_granted_scopes` and `login_hint` in the built URL for each target (review fix 2026-12-10: `include_granted_scopes` removed, the test now asserts it is absent; see design D2)
- [x] 1.2 Read `scope` from the token response into `OAuthTokens` (granted set, nullable for old responses); verify a client test that parses a response with `calendar` only and one with both scopes
- [x] 1.3 `GoogleOAuthController.authorize`: take `returnTo` (`ASSISTANT` | `SETTINGS`, default `SETTINGS`) into `state`, pass the caller's login email as `login_hint`; reject any other `returnTo` value; verify controller tests for both values, the default, and an unknown value rejected
- [x] 1.4 `GoogleOAuthController.callback`: for each granted scope upsert its row (`GOOGLE_CALENDAR`, `GMAIL`) with the same tokens; skip `GMAIL` when the bot has an enabled `SMTP` integration; redirect to `/dashboard/bots/{id}` or `/settings` with `?google=connected|partial|cancelled`; a Google `error` with a valid state returns to that page as `cancelled`; verify controller tests for: both granted, calendar only, SMTP present (no GMAIL row), cancel, state of another user (no write, `/dashboard`) (review fix 2026-12-10: a connected row is replaced only when the consent's target names it; Settings' Calendar/Gmail buttons send `GOOGLE_CALENDAR`/`GMAIL`; a reconnected Calendar drops a chosen calendar the new account cannot write to; controller tests added)
- [x] 1.5 Next proxy `app/api/google/authorize/route.ts`: forward `returnTo`, accept `type=GOOGLE`; verify `npm run lint` and a manual request to the route returns a redirect to accounts.google.com with both scopes
- [ ] 1.6 Add `calendar` and `gmail.send` to the Google Cloud OAuth consent screen (operator step) and record the app's publishing and verification status in the operator's home-server runbook (private) (Google section); verify the consent screen lists both scopes

## 2. Connection state and the move-in line

- [x] 2.1 Add the domain enum `Connection { WHATSAPP, INSTAGRAM, GOOGLE_CALENDAR, GMAIL }`; change `AnnounceChannelService.announce` to take a set of `Connection` and map the existing WhatsApp/Instagram callers; verify `AnnounceChannelServiceTest` and the four caller service tests still pass unchanged in behaviour
- [x] 2.2 `OwnerThreadCopy.movedIn` Google variants (calendar, gmail, both) in en/es/va; call `announce` from the Google callback with the connected set, failures swallowed; verify a callback test asserts one announcement naming only granted tools and none on cancel
- [x] 2.3 `BotResponse` (and the Next types): `googleCalendarConnected`, `gmailConnected`, `emailSender` (`GMAIL` | `MAILBOX` | none, with the mailbox address); verify a controller test for each combination

## 3. The assistant knows and offers Google

- [x] 3.1 `ActionCard.CONNECT_GOOGLE` (varchar, no migration); verify a persistence IT round-trips a message with it
- [x] 3.2 `OwnerAgentToolkit.buildBotContext`: `tools: google calendar connected|not connected; email sending via gmail|<mailbox>|not set up`; verify toolkit tests for calendar only, Gmail, and mailbox cases
- [x] 3.3 Rename `offer_channel_connection` to `offer_connection` with targets `whatsapp|instagram|google`; for `google` refuse when Calendar is connected and email sending is set up; prompt rule extended to the `tools:` line; still absent in `Mode.TASK`; verify dispatcher tests for google offer, google refusal, the renamed whatsapp/instagram paths, and task-mode toolset
- [x] 3.4 Update the CLAUDE.md connect-cards note: `CONNECT_GOOGLE`, `offer_connection`, the `tools:` line, Calendar/Gmail are integrations and never `ConversationChannel`; verify the note names all four

## 4. Frontend: one Google flow everywhere

- [x] 4.1 `useGoogleConnect(botId, returnTo)` (full-page redirect to the authorize route); verify lint/build and that it is the only place building the Google authorize URL (`grep` for `/api/google/authorize`)
- [x] 4.2 Settings → Integrations Google Calendar and Gmail cards use `useGoogleConnect(botId, "SETTINGS")`; verify locally that both cards start the same combined consent and return to Settings (checked locally 2026-12-10: the Settings card and the assistant-page card both send `type=GOOGLE` with their own `returnTo`; the backend redirect asks for `calendar gmail.send` with `include_granted_scopes` and `login_hint`; `GOOGLE_CALENDAR` / `GMAIL` aliases request the same set; an unknown `returnTo` is 400. The real return after Google consent is 6.2)
- [x] 4.3 Assistant page "What I can do" group with one Google card (Calendar and Gmail lines, live state, mailbox shown as sender when `emailSender = MAILBOX`); not shown in `ChannelChips`; verify locally on an assistant with nothing, with Calendar only, and with an SMTP mailbox (checked locally 2026-12-10 with seeded integration rows: nothing, Calendar only, Calendar + SMTP mailbox ("Sends from shop@example.test", no button); header still "Not on any channel yet")
- [x] 4.4 `OwnerThreadPanel` draws `CONNECT_GOOGLE` cards from live state (Connect / connected), never expiring; verify locally that an old card turns to connected after connecting from Settings (checked locally 2026-12-10: a stored `CONNECT_GOOGLE` message showed Connect with nothing connected and "Connected" with no action after Calendar and Gmail were connected underneath it)
- [x] 4.5 The Google card is a pet drop target while something is missing; drop does nothing when fully connected; Connect button stays the tap/keyboard path; verify locally with mouse, touch emulation and keyboard only (checked locally 2026-12-10 by driving the real pointer handlers: mouse drag with edge auto-scroll, Signal Green ring, ghost, drop starts Connect Google; touch needs the 300 ms hold, a quick swipe does nothing, Escape cancels; no ring and no navigation on a fully connected card; Tab reaches Connect Google with focus-visible and Enter starts it; the pet is not focusable)
- [x] 4.6 Read `?google=` once on the assistant page and Settings, show which tools were connected (or that nothing changed), then remove it from the URL; verify locally for connected, partial and cancelled (checked locally 2026-12-10: connected, partial and cancelled on the assistant page and Settings; the notice follows the live state, not the flag; the flag is stripped from the URL)
- [x] 4.7 Translations for the group, card, notices and card copy in en/es/va; verify the translations type check and each language renders

## 5. Owner calendar tools

- [x] 5.1 `CalendarGateway`: `listEvents(token, calendarId, from, to, max)` (single events, ordered, ≤ 50, ≤ 31 days), `updateEvent`, `deleteEvent` (`sendUpdates=all`); event records carry attendees; verify `GoogleCalendarGatewayTest` against recorded JSON for each call and the 31-day guard
- [x] 5.2 Owner tool `list_calendar_events(from, to)` (ungated, business clock, opaque `[ref]` per event, "more events" note past 50, Connect Google hint when not connected); verify dispatcher tests for a day, a range, over 50 events, not connected, and the chosen calendar id used via `calendarIdOf`
- [x] 5.3 `update_calendar_event(ref, …)` / `cancel_calendar_event(ref)`: resolve the ref to the Google event id at staging; dashboard thread → `AssistantProposal.Kind.UPDATE_CALENDAR_EVENT` / `CANCEL_CALENDAR_EVENT` via `ProposalDrafts`; WhatsApp thread → `pending_owner_actions`; summary names attendees who will be notified; unknown ref refused; verify tests for staging on each channel and an unknown ref
- [x] 5.4 Execute both kinds on Approve and on YES through the existing executors, logging EXECUTED / CANCELLED / EXPIRED in `owner_action_log`; verify tests for approve, decline, expiry and a WhatsApp non-YES reply
- [ ] 5.5 Owner prompt and tool descriptions: read before changing, never guess an event from its title, creating stays unconfirmed; verify one real owner turn locally ("what do I have tomorrow?" then "cancel the 10:00") produces a read and an Approve card

## 6. Integration

- [x] 6.1 Run `mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external` then the module tests, and `npm run lint && npm run build` in `frontend/`; verify all green
- [ ] 6.2 End to end on a real Google test account locally: Connect Google from the assistant page, approve both, land back on the page, see the move-in line and both tools connected; repeat unticking Gmail; repeat from Settings
- [ ] 6.3 After deploy, connect a real Google account on production and confirm the consent screen shows both scopes on one screen and the owner returns to the assistant page

## Workflow follow-up

- Archive `assistant-connects-channels` before starting this change's apply, so `ActionCard`, the offer tool and the move-in service exist as specified.
- Archive this change before `gmail-read-access`, whose `google-account-connection` delta modifies this change's spec.
- If Google verification for `calendar` / `gmail.send` is not done, start it before announcing the feature.
