# Design

## Context

See `proposal.md` for the motivation. The current state that shapes the approach:

- **Creation** (`POST /api/bots`, `CreateBotRequest{name, personality, avatarUrl}`) already works
  without a channel. The WhatsApp number is attached later by onboarding. Only the dashboard copy
  and the status pill (`bot.status`, a WhatsApp state) make a channel-less bot look broken.
- **`BotResponse`** carries WhatsApp (`status`, `whatsappNumber`) and Instagram
  (`instagramConnected`) state.
- **Avatars** are a data URL or a URL in `bots.avatar_url`. `SyncBotAvatarService` pushes that
  string to WhatsApp as the profile photo (manual, non-coexistence only), and `importFromWhatsapp`
  overwrites it.
- **The pet** is `components/landing/AssistantMascot.tsx` (SVG, `palette` prop). Its seven colours
  are a private `COLORS` constant in `components/landing/BotSimulator.tsx`.
- **The AI turn context** is assembled separately per channel. The WhatsApp turn
  (`IngestIncomingWhatsappMessageService.runAiTurn`) builds the richest `AiRequest`, mixing
  per-bot context (integrations, catalog, menu, time and cutoff blocks, appointments,
  meal-planner flag) with per-conversation context (referral discount, purchase history,
  meal-planner state, customer memory). `customer_memory` and `request_human_handoff` are
  unconditional tools in `AnthropicAiGateway.buildTools`. The rest are switched on by request
  flags.
- **Spend**: paid calls go through `UsageMeter`. An entry point opens
  `SpendAttribution.forBot(id)`, and user-facing entry points check `SpendGuard.capReached`
  first.
- **Locales**: en, es and va in `frontend/lib/translations.ts`.

## Goals / Non-Goals

**Goals:**
- Reach the specs with no breaking change to any API consumer (`/api/v1`, webhooks, the voice
  agent) and no route renames.
- The test chat reuses the production prompt path, so what the owner sees matches what customers
  get.
- Keep one definition of the pet colours in the frontend.

**Non-Goals:**
- No refactor of the WhatsApp turn builder beyond what the test chat needs (see Decision 4).
- No persistence of test transcripts, and no "share this test" link.
- No change to how `/api/v1` or the voice agent read avatars.

## Decisions

### 1. Wording only, identifiers untouched
Rename owner-facing strings in `translations.ts` (en/es/va) and the hard-coded strings on the
affected pages. Keep `/bots` routes, `bots` tables, `Bot` classes and API paths.
*Alternative:* rename the routes to `/assistants` with redirects. Rejected: churn across about 40
API proxy routes, docs links and bookmarks, for no owner-visible gain.

### 2. Pet appearance = `bots.avatar_mascot` + a rendered JPEG in `avatar_url`
- Migration **V126** adds `bots.avatar_mascot VARCHAR(16) NULL`.
- The domain gets an `AssistantPetColor` enum (`GREEN, SKY, SUNFLOWER, CORAL, LILAC, TANGERINE,
  NIGHT`, lower-case on the wire).
- `Bot` gains `choosePet(color, renderedImageDataUrl, now)`, which sets both fields.
  `changeAvatar(url, now)` (photo, URL, WhatsApp import, removal) now also clears
  `avatar_mascot`. This one rule enforces "pet or photo, never both" for every caller, including
  `importFromWhatsapp`.
- The dashboard renders the JPEG client-side: serialize the `AssistantMascot` SVG with the chosen
  palette, draw it centred at about 80% on a 512x512 white canvas, then `toDataURL("image/jpeg")`.
  This reuses `AvatarField`'s existing canvas path. It sends `{avatarMascot, avatarUrl}`.
  `avatarMascot` set means `choosePet`. `avatarUrl` alone means `changeAvatar`. When the request
  sets `avatarMascot`, the server requires `avatarUrl` to be a `data:image/jpeg` URL under the
  existing size bound.
- `BotResponse` gains `avatarMascot`. `BotAvatar` draws the live SVG when it is set, `avatarUrl`
  otherwise, and the green pet when both are null (replacing the initial letter).

*Alternatives:*
- Encode the pet as a pseudo-URL in `avatar_url` (`mascot:sky`). Rejected: every image consumer
  (WhatsApp push, `<img>`) would break or need special-casing.
- Rasterize on the server. Rejected: it needs an SVG renderer in the JVM, while the browser
  already has one and the existing upload path already rasterizes there.

### 3. One colour list, shared by the landing and the dashboard
Move `COLORS` from `BotSimulator.tsx` into `frontend/lib/assistant-pets.ts`, which exports
`PET_COLORS` (id, localized name, `MascotPalette`). `BotSimulator` and the dashboard picker both
import it. The backend enum holds only the ids. It is a second declaration point, like the
Instagram template limits, and the enum comment says so. The frontend has no unit-test runner
for TS, so the frontend side is a `PetColorId` string union that the type checker enforces, and a
backend unit test pins the enum to the same seven ids, with a comment naming
`lib/assistant-pets.ts`.

### 4. Test chat: a stateless endpoint on the WhatsApp per-bot context, with every tool stubbed
- **API**: `POST /api/bots/{id}/test-chat` with
  `{history: [{role: "customer"|"assistant", text}], message}`, answered by `{reply}` or
  `{error, retryAfterSeconds?}`. A Next proxy route goes under `app/api/bots/[id]/test-chat`.
- **`TestChatService`** (core-application), in this order:
  1. Ownership check (`assertOwnedBy`, not-found on mismatch).
  2. Validation (message 1 to 2,000 characters; keep the last 20 history entries, each truncated
     to 2,000).
  3. Rate limit.
  4. Open `SpendAttribution.forBot`, then return a cap-reached result if `capReached`.
  5. Build the `AiRequest`.
  6. `processMessage`; if tools were called, stub them and `processWithToolResults`.
  7. Return the reply.

  The history becomes transient `Message` values that are never saved.
- **Context parity**: extract the per-bot half of `IngestIncomingWhatsappMessageService.runAiTurn`
  (integration flags, knowledge, sellables, appointments, the time, cutoff, batch-preorder and
  menu blocks, the meal-planner flag, business profile) into one package-level builder,
  `CustomerTurnContext`. The WhatsApp turn then adds its per-conversation parts on top: referral
  discount, purchase history, meal-planner state, memory. The test chat uses the builder with
  those parts empty, and appends a short test-mode directive to `menuContext`. The extraction is
  mechanical and covered by the existing `IngestIncomingWhatsappMessageService` tests.
- **Every tool call is stubbed generically**. The test dispatcher has no per-tool branches. For any
  tool name it returns: "TEST MODE: `<name>` was not run. Tell the customer, in your own voice,
  what would happen in a real conversation. Never say it was done." This covers future tools by
  default, which no allowlist would.
  - Server-side `web_search`/`web_fetch` run inside the model call. They are reads and are allowed.
  - Catalog and menu context reads (`CatalogProductCache`) are reads and are allowed.
- **Rate limit**: an in-memory sliding window per bot id (30 per 10 min), in the style of
  `LinkCodeAttempts`. That is acceptable for the single-instance home server, and the note
  carries over to any scale-out plan.
- **Synchronous**: the request blocks on the model call (typically 2 to 10 s). The dashboard shows
  a typing indicator. The burst queue is not involved because nothing is persisted.

### 5. Dashboard information architecture
- **Creation page**: name, then the appearance picker (pet colour swatches as in the landing, plus
  "use a photo", which reveals the existing `AvatarField` upload), then "What does your business
  do?" (the personality textarea, copy reframed). Green is pre-selected. The whitelist notice is
  removed from this page.
- **Detail page**: the header shows the pet, the name and channel chips. A large test chat panel
  comes first, then a **Channels** section of cards: WhatsApp (main, existing connect flow, plus
  the whitelist notice while reply mode is WHITELIST), Instagram (existing). The existing integrations and personality cards
  follow. The Announcements link renders only when `whatsappNumber` is set.
- **List and summary**: the status pill becomes chips built from `status === "CONNECTED"` and
  `instagramConnected`. With neither, the row shows a neutral "Not on any channel yet".

### 6. DESIGN.md
Amend the pet entry: the dashboard may show the pet in the owner's chosen colour as the
assistant's identity. The colour is never used for controls, chips or text, so the One Signal Rule
still holds.

## Risks / Trade-offs

- **[Risk]** The context-builder extraction could change a live WhatsApp prompt.
  → Mitigation: run the existing `IngestIncomingWhatsappMessageService` tests unchanged, and add
  one equality test that the builder output matches the pre-extraction request for a fixture bot.
- **[Risk]** Test chat cost abuse or loops. → Mitigation: the rate limit, the 20-entry and
  2,000-character caps, the spend cap and owner-only access.
- **[Risk]** The model ignores the stub and claims an action happened. → Mitigation: the stub
  wording is explicit and the panel is permanently labelled as a test. This is a residual,
  accepted for a test-only surface.
- **[Trade-off]** Stubbing read tools such as `check_calendar` means the test chat cannot show real
  availability. This is accepted: it avoids a per-tool read/write classification that would rot.
- **[Trade-off]** The pet JPEG is rendered by the client, so the server trusts that it matches
  `avatar_mascot`. A tampered client only hurts its own avatar.
- **[Risk]** The `DESIGN.md` working tree already has uncommitted edits. → Mitigation: the
  implementation edits only the pet entry and leaves the other hunks alone.
## Migration Plan

1. Deploy the backend with V126 (additive nullable column, so no backfill and safe for old
   frontends).
2. Deploy the frontend. Existing bots keep their photos. Bots without an avatar start showing the
   green pet (display only, nothing written).
3. Rollback: redeploy the previous images. The extra column is ignored, and a pet's JPEG in
   `avatar_url` keeps rendering as an ordinary photo.

## Open Questions

- Whether `/reset`-style "start over" belongs in the test chat header or only a clear button.
  Copy-level, decided during implementation.
- The exact wording of the chips and of the "not on any channel yet" state in va. This needs a
  native-speaker pass before release.
