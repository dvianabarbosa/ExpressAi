# Tasks

## 1. Storage and domain

- [x] 1.1 Add V130: nullable `messages.action_card varchar(32)` and `conversations.owner_greeted_at timestamptz`; verify Flyway applies it on a local Postgres and the old jar still starts against it
- [x] 1.2 Add the `ActionCard` enum (`CONNECT_WHATSAPP`, `CONNECT_INSTAGRAM`) on `Message`, mapped in `MessageJpaEntity`; verify a persistence IT round-trips a message with and without a card
- [x] 1.3 Add `owner_greeted_at` to `Conversation` with a repository compare-and-set claim; verify an IT where two concurrent claims yield exactly one winner

## 2. Greeting and default mode (owner-assistant-thread)

- [x] 2.1 In `OwnerThreadService.view`, when the thread has no messages and the bot has no connected channel, claim the greeting, post the fixed greeting (PROACTIVE, `CONNECT_WHATSAPP`, bot language en/es/va) and advance `ownerReadAt`; verify unit tests for: first visit greets once, unread is 0, a bot with WhatsApp is not greeted, a thread with messages is not greeted, a second view does not greet again, reset keeps the greeting and does not re-greet
- [x] 2.2 Return each message's `actionCard` in the owner-thread response and `ownerThreadStarted` in `BotResponse` (and the Next proxy types); verify controller tests for both fields
- [x] 2.3 `AssistantPanel`: open on the owner thread when no channel is connected and `ownerThreadStarted` is false, `?chat=` still wins; the greeting's "Try me as a customer" switches to the test chat; verify by opening a fresh assistant locally (see local-full-stack verify) and an assistant with WhatsApp

## 3. Shared connect flow (assistant-channel-connection)

- [ ] 3.1 Move the WhatsApp connect state out of `page.tsx` into `useWhatsappConnect` (SDK, preflight, `launchSignup`, Embedded Signup listener, result handling) without behaviour change; verify `npm run lint`, `npm run build`, and that the channel card's Connect still opens the preflight then Meta's popup locally (hook moved, lint/build green, card and preflight checked locally; Meta popup not exercised, covered by 7.3)
- [ ] 3.2 Add `useInstagramConnect` around the existing connect start and a page-level context exposing `start(channel)` for both; verify the Instagram Connect button still redirects to the OAuth start (hooks and context in place; locally the start call fails for lack of IG credentials, so the redirect is still unverified)
- [x] 3.3 Draw connect cards in `OwnerThreadPanel` from `actionCard`, with "Connect" calling `start(channel)` and "Done" derived from the bot's live channel state; verify locally: a WhatsApp card on an unconnected bot opens the same preflight, and on a connected bot shows done with no action
- [x] 3.4 Translations for the greeting, both cards and the move-in line in en, es and va; verify the translations type check passes and each language renders on the page

## 4. The agent knows and offers (assistant-channel-connection)

- [x] 4.1 Add the `channels:` line to `OwnerAgentToolkit.buildBotContext` (WhatsApp, Instagram, website chat, voice calls); verify a toolkit test for a bot with only Instagram connected
- [x] 4.2 Add the ungated `offer_channel_connection(channel)` tool to the owner gateway (not in `Mode.TASK`) and attach its card to the reply stored for that turn; refuse an already connected channel with an error string; add the prompt rule that only the `channels:` line proves a connection; verify dispatcher tests for offer, already-connected refusal, unsupported channel, and that a task-mode toolset lacks the tool
- [x] 4.3 Run one real owner turn locally against the Anthropic stub or a real key ("take over my WhatsApp"); verify the stored reply carries `CONNECT_WHATSAPP` and the panel draws the card

## 5. Drag the pet (assistant-channel-connection)

- [x] 5.1 Make the header pet a pointer-events drag source (mouse, long-press on touch) with the WhatsApp and Instagram channel cards as drop zones while unconnected; a drop elsewhere or on a connected card does nothing; respects `prefers-reduced-motion`; verify locally with a mouse and in a mobile viewport with touch emulation that a drop opens the same flow as the button
- [x] 5.2 Check the tap and keyboard path: every channel that accepts a drop has a reachable Connect button; verify by keyboard-only navigation on the assistant page
- [x] 5.3 Add the drag rule to `DESIGN.md` (drop highlight uses Signal Green, never the pet colour; drag is never the only path); verify the section reads consistently with the existing pet rule

## 6. Move-in line (assistant-channel-connection)

- [x] 6.1 Add `AnnounceChannelService.announce(bot, channel)` posting the fixed PROACTIVE line to the owner thread, failures logged with ids only and swallowed; verify unit tests for success and for a failing messenger not breaking the caller
- [x] 6.2 Call it after the successful save in `OnboardCoexistenceNumberService`, `AttachExistingWhatsappNumberService`, `CreateBotService` (with a number) and `ConnectInstagramService`; verify each service test asserts one announcement on success and none on failure
- [x] 6.3 Update the CLAUDE.md assistant-supervisor/owner-thread notes with the connect cards, the greeting rule and "the agent offers, it never connects"; verify the note names `action_card` and `offer_channel_connection`

## 7. Integration

- [x] 7.1 Run the backend suite (`mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external`, then the module tests) and `npm run lint && npm run build` in `frontend/`; verify all green
- [ ] 7.2 End-to-end locally: create a new assistant, land on the greeting, drag the pet onto WhatsApp, see the preflight; connect Instagram in a test account (or simulate the connect service) and see the move-in line and the card turn done
- [ ] 7.3 Walk through a real WhatsApp Embedded Signup on production with a test number after deploy and confirm the move-in line and the card state

## Workflow follow-up

- Archive `assistant-first-dashboard` before archiving this change, so the main specs it builds on exist.
- Archive this change after the production walk-through.
- Change B (the assistant's desk, pet states, supervisor on) is a separate change.
