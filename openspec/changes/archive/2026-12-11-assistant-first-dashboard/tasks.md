# Tasks

Backend verification needs fresh jars first. Before trusting a per-module test run, run
`mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external`.
Select tests with commas plus `-Dsurefire.failIfNoSpecifiedTests=false`; `A+B` runs nothing.
Frontend verification is `npx tsc --noEmit`, `npm run lint` and `npm run build` in `frontend/`,
plus the named browser checks against `npm run dev`.

## 1. Pet appearance: domain and persistence

- [x] 1.1 Add the `AssistantPetColor` enum (core-domain) with the seven ids and lower-case wire parsing that rejects unknown values; verify with a new unit test pinning exactly `green, sky, sunflower, coral, lilac, tangerine, night` and rejecting `magenta`
- [x] 1.2 Add `avatarMascot` to `Bot`: `choosePet(color, jpegDataUrl, now)` sets both fields, and `changeAvatar` clears the pet; verify with `Bot` unit tests for pet→photo, photo→pet, removal, and WhatsApp import clearing the pet
- [x] 1.3 Add migration `V126__bots_avatar_mascot.sql` (nullable `VARCHAR(16)`) and map it in the JPA entity/mapper; verify with the persistence IT round-tripping a bot with and without a pet
- [x] 1.4 Extend `CreateBotRequest`/`UpdateBotRequest` with `avatarMascot` and `BotResponse` with `avatarMascot`. The controller routes `avatarMascot` to `choosePet` (requiring a `data:image/jpeg` `avatarUrl` within the existing size bound) and `avatarUrl` alone to `changeAvatar`; verify with controller tests for valid pet, unknown colour (400), pet without JPEG (400) and photo clearing the pet

## 2. Pet appearance: dashboard

- [x] 2.1 Create `frontend/lib/assistant-pets.ts` exporting `PET_COLORS` and the `PetColorId` union, moved from `BotSimulator.tsx`, and switch `BotSimulator` to import it; verify `tsc` passes and the landing simulator shows the same seven swatches as before in the browser
- [x] 2.2 Update `BotAvatar` to draw the live `AssistantMascot` when `avatarMascot` is set, the photo otherwise, and the green pet when neither is set, with no animation at list sizes and none under reduced motion; verify in the browser on the list (a legacy bot without an avatar shows the green pet) and with reduced motion emulated
- [x] 2.3 Build the appearance picker (pet swatches plus "use a photo" revealing the existing upload/URL field) and the client-side 512×512 JPEG render of the chosen pet; verify by choosing coral in settings, saving, reloading (coral pet shown), and confirming `avatarUrl` is a JPEG data URL of the pet
- [x] 2.4 Check that the pet push to WhatsApp works through the unchanged push path; verify on a non-coexistence test number, or, if none is available, by confirming the stored JPEG decodes at 512×512 and recording that the live push is owed
  - 2026-12-07: stored pet JPEG decodes at 512×512 (19 KB, white ground, pet centred); no non-coexistence test number was available, so the live WhatsApp push is **owed**.
- [x] 2.5 Amend the pet entry in `DESIGN.md` (pet colour is identity, never UI accent), leaving the unrelated uncommitted hunks untouched; verify with `git diff DESIGN.md`, where only the pet entry changes from this task

## 3. Test chat: backend

- [x] 3.1 Extract the per-bot half of `IngestIncomingWhatsappMessageService.runAiTurn` into a `CustomerTurnContext` builder and have the WhatsApp turn use it plus its per-conversation parts; verify that the existing `IngestIncomingWhatsappMessageService` tests pass unchanged and that a new test shows the built `AiRequest` equals the pre-extraction one for a fixture bot
- [x] 3.2 Implement `TestChatService` (ownership, validation caps, 30-per-10-minutes in-memory per-bot limiter, `SpendAttribution.forBot`, cap check, the builder with empty per-conversation context and the test-mode directive, transient history, generic stub for every tool call, follow-up call); verify with unit tests for each spec scenario: no channel, oversized message, 21+ history trimmed, rate limit hit with no model call, cap reached with no model call, a `create_order_checkout` call stubbed with no toolkit or repository writes, a handoff stubbed with no conversation saved
- [x] 3.3 Add `POST /api/bots/{id}/test-chat` (controller + DTOs) mapping not-owned to 404, validation to 400 and the rate limit to 429 with `retryAfterSeconds`; verify with controller tests for each status
- [x] 3.4 Check spend metering end-to-end; verify locally that one test message writes a `usage_events` row with the bot id set (not unattributed)
  - 2026-12-07: verified through the real `AnthropicAiGateway` pointed at a local stub endpoint (no paid call): every test-chat model call wrote a `CHAT` row carrying the bot id.
- [x] 3.5 Document the test chat in the root `CLAUDE.md` (stateless, every tool stubbed, a new tool is stubbed by default, single-instance limiter); verify the section exists and names the endpoint

## 4. Test chat: dashboard

- [x] 4.1 Add the Next proxy route `app/api/bots/[id]/test-chat/route.ts` forwarding auth and status codes; verify with `npm run build` and a 429 surfacing in the browser after rapid sends
- [x] 4.2 Build the test chat panel (labelled as a test, transcript in `sessionStorage` per bot, clear button, typing indicator, last 20 messages sent, error states for 429 and cap reached); verify in the browser on a bot with no channel: ask a question answered from its knowledge, edit the personality and see the next reply follow it, clear the transcript, reload and confirm the transcript persists within the session

## 5. Assistant-first dashboard

- [x] 5.1 Reword the owner-facing "bot" strings to "assistant"/"asistente"/"assistent" across the sidebar, list, summary, creation and detail screens in en/es/va; verify by grepping those pages and their translation keys for owner-visible "bot"/"Bot" (none left) and opening each page in all three locales
- [x] 5.2 Rebuild the creation page (name, appearance picker with green preselected, "What does your business do?", no WhatsApp notice) and redirect to the detail page; verify by creating an assistant with the sky pet in the browser, landing on its detail page with the test chat visible, and seeing that an empty description is refused
- [x] 5.3 Restructure the detail page: header chips, test chat first, a Channels section (WhatsApp first and marked main, with the whitelist notice while in WHITELIST mode; Instagram), and Announcements shown only with a WhatsApp number; verify in the browser on a no-channel bot (neutral state, no announcements link) and on a connected bot (chips, notice, announcements)
- [x] 5.4 Replace the status pill on the list and summary with WhatsApp/Instagram chips and the neutral "not on any channel yet"; verify in the browser with one connected and one unconnected bot, light and dark themes, at 375 px width
- [x] 5.5 Confirm the pet colour never tints controls; verify on a coral assistant's detail page that buttons, focus rings and active nav stay Signal Green

## 6. Integration check

- [x] 6.1 Full run: `mvn test` in `backend/` and `npx tsc --noEmit && npm run lint && npm run build` in `frontend/`, all green; then walk a new account in the browser from sign-in through creating an assistant with a pet, chatting in the test chat, and opening the WhatsApp channel card
- [x] 6.2 Run `openspec validate assistant-first-dashboard --strict` and verify it passes

## Workflow follow-up

- Native-speaker pass on the va strings before release (design Open Questions).
- Update the public user guide (docs site) for the assistant-first flow and test chat after merge.
- Deploy per `docs/runbooks/home-server.md` (V126 is additive), then archive the change.
