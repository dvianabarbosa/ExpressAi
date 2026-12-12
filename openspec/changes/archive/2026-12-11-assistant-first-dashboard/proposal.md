# Proposal

## Why

ExpressAi is changing what it sells. The owner no longer buys a WhatsApp bot: they build an AI
assistant for their business, and WhatsApp is the main channel it can work on, not a requirement.
The dashboard still treats the WhatsApp connection as the bot's whole state. A new bot is shown as
`DISCONNECTED` and "starts silent", and nothing in the dashboard lets the owner talk to it. An owner
who has not connected a number yet has nothing to see and nothing to do. The landing page already
promises something different: a pet in the owner's own colour that learns their business
(`BotSimulator`). The product has to keep that promise once the owner signs up.

## What Changes

- **The assistant becomes the dashboard's main object.** Owner-facing copy says "assistant" instead
  of "bot" (sidebar, list, creation, detail page, summary) in en, es and va. Routes, API paths,
  database tables and backend names stay `bots`.
- **Creating an assistant needs no channel.** The creation form asks for a name, an appearance (pet
  plus colour, or an uploaded photo) and what the business does. The WhatsApp-specific "Your bot
  starts silent" notice moves out of creation and into the WhatsApp channel card, where it applies.
- **New: a test chat in the dashboard.** The owner can talk to their assistant on its detail page
  without connecting any channel. The test chat uses the same personality, knowledge, business
  profile and menu context as a real customer turn. Nothing is persisted, and no tool has a real
  effect: no payment link, no handoff pause, no memory write, no reminder.
- **Channels become an optional section of the assistant.** WhatsApp is listed first and marked as
  the main channel, followed by Instagram. Each channel shows its own connection
  state. The single status pill (`CONNECTED` / `DISCONNECTED`) on the list, summary and detail
  header is replaced by per-channel chips, and an assistant with no channel reads as "not on any
  channel yet", not as an error.
- **Actions that only work on WhatsApp are hidden until WhatsApp is connected.** The announcements
  link is hidden until the assistant has a WhatsApp number. The Templates tab already depends on a
  WABA id.
- **New: the pet as an avatar.** The owner can pick the landing's assistant pet in one of its seven
  colours (green, sky, sunflower, coral, lilac, tangerine, night) as the assistant's avatar, instead
  of uploading a photo. The dashboard draws the pet live. A JPEG of it is also stored as the avatar
  image, so the WhatsApp profile-photo push and every other reader of `avatar_url` keep working
  unchanged. An assistant with no avatar shows the green pet instead of an initial letter.
- `DESIGN.md` gains one rule: the pet's colour is the assistant's identity. It is drawn only on the
  pet and never tints dashboard UI, so the one-accent rule still holds.

Not in this change: a chat-first dashboard run by the owner admin agent (option B from
exploration); pet shapes other than the existing one; AI replies on the website widget (`WEB`
threads stay a relay to the owner); renaming routes, APIs or tables; the creatives brand palette
(`brandBackground/Text/Accent`), which stays separate.

## Capabilities

### New Capabilities
- `assistant-workspace`: how the dashboard presents an assistant. Assistant-first wording,
  channel-free creation, the channels section, per-channel connection state in place of a single
  status, and WhatsApp-only actions shown only when WhatsApp is connected.
- `assistant-appearance`: an assistant's avatar. The pet in one of a fixed set of colours, or an
  uploaded photo, how the choice is stored and validated, the default appearance, and how a pet
  avatar reaches WhatsApp.
- `assistant-test-chat`: talking to an assistant from the dashboard with no channel. What context
  the turn uses, the guarantee that no tool has a real effect, that nothing is persisted, the
  history and size limits, rate limiting, ownership, and spend metering and the spend cap.

### Modified Capabilities
<!-- None: openspec/specs/ has no capabilities yet. -->

## Impact

- **Frontend**:
  - `app/dashboard/bots/new/page.tsx`: the new creation form.
  - `app/dashboard/bots/[id]/page.tsx`: header, test chat, channels section.
  - `app/dashboard/bots/page.tsx` and `app/dashboard/page.tsx`: channel chips.
  - `components/Sidebar.tsx`: wording.
  - `components/BotAvatar.tsx` and `components/AvatarField.tsx`: pet avatar and colour picker.
  - `components/landing/AssistantMascot.tsx` and the `COLORS` list in `BotSimulator.tsx`: the colour
    list moves to a shared module that both use.
  - `lib/translations.ts`: en/es/va.
  - A new Next proxy route for the test chat.
- **Backend**:
  - A new migration (V126): `bots.avatar_mascot`.
  - `Bot` entity: the create/update avatar paths take a pet colour.
  - `BotDtos`, `BotResponse`.
  - New `TestChatService`, and a `POST /api/bots/{id}/test-chat` controller.
  - Reuses `AiGateway`, `BotKnowledgeLoader`, `BusinessProfilePrompt` and `FoodOrderingToolkit` menu
    context, `SpendAttribution` and `SpendGuard`.
- **Docs**: the `DESIGN.md` pet section and the `CLAUDE.md` project notes. The public user guide is
  out of scope here and owed afterwards.
- **Cost**: every test chat message is a paid model call on the customer-chat model. It is metered
  and counts toward the monthly spend cap like any customer turn.
