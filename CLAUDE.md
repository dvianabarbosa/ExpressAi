# ExpressAi

## Deploying

Self-hosters follow `docs/self-hosting/`. `deploy/home/deploy-home.sh` ships the compose stack in
`deploy/home/` to a server over ssh. It requires `HOME_HOST` (`user@host`) and has no default;
`--build` rebuilds the jar and images first, `--config` pushes only env and compose changes.
Never commit hostnames, addresses, account ids or secrets: they belong in the operator's private
configuration.

## Design Context

- `PRODUCT.md` (repo root) — strategic design context: register **product** (owner dashboard is the primary surface; www/hr landings are brand surfaces), platform web, users, positioning ("business-in-a-bot"), personality (sharp, fast, pro), anti-reference (Enterprise SaaS), WCAG AA + mobile-first.
- `DESIGN.md` (repo root) — the visual system ("The Back Office"): zinc dual-theme, single Signal Green `#25D366` accent, flat border-drawn depth, 14px UI baseline. Frontmatter tokens are normative.

Read both before any frontend design or UI work in `frontend/`.

## Credential storage and log content

OpenSpec change `openspec/changes/archive/2026-12-09-account-secrets-one-door/`.

- **Credential storage**: Every credential stored to act on a customer's behalf (Instagram access
  tokens, Google Calendar/Gmail access and refresh tokens, SMTP/IMAP passwords, webhook signing
  secrets) is encrypted at rest using `SecretCipher` (AES-256-GCM, `v1:` prefix).
  **A new stored credential goes through `SecretCipher` in its adapter**. Reads accept legacy plain
  text transparently via `SecretCipher.readStored`. The web app never stores credentials or assistant
  data.
- **Log content**: Application logs of the backend and web app never contain customer-written text
  (message content, transcripts, email bodies, assistant replies) or credentials (tokens, passwords,
  API keys, secrets). Logs record ids, counts, durations and statuses only. External provider error
  response bodies must be passed through `LogText.bounded` (300 chars max).

## Assistant-first dashboard: pet avatars and the test chat

OpenSpec change `openspec/changes/archive/2026-12-11-assistant-first-dashboard/`. The owner builds an **assistant**;
WhatsApp is its main channel, not a prerequisite. Owner-facing copy says "assistant"; routes,
APIs, tables and classes stay `bots`.

**Pet avatar** (`bots.avatar_mascot`, `avatar_hair`/`avatar_hair_color`/`avatar_glasses`):
the landing's `AssistantMascot` in one of seven colours, optionally with hair (long, curly, bun),
a hair colour and glasses. The lists live in `frontend/lib/assistant-pets.ts` AND the enums
`AssistantPetColor`, `AssistantPetHair`, `AssistantPetHairColor` and `AssistantPetGlasses` (change
both sides together; each enum's `*Test` pins the list). The look is the `PetLook` value type
(`hair` and `hairColor` both set or both null) and is saved and cleared as a whole. Choosing a pet
stores its look plus a 512 px JPEG render in `avatar_url` (rendered in the browser by
`AvatarField`), so the WhatsApp push and every image reader work unchanged. **Pet or photo, never
both**: `Bot.changeAvatar` (photo, URL, removal, WhatsApp import) clears the whole look, accessories
included; `Bot.choosePet` refuses a pet without a `data:image/jpeg` render. No pet and no photo
renders as the green pet. The pet colour is identity, never UI accent (DESIGN.md).

**Test chat** (`POST /api/bots/{id}/test-chat`, `TestChatService`): the owner talks to the
assistant from its page with no channel connected. **Stateless**: the browser keeps the
transcript in `sessionStorage` and sends the last 20 turns (2 000 chars each, new message ≤ 2 000);
nothing is persisted, so it never touches conversations, metrics, alerts or memory. The prompt is
the WhatsApp turn's per-business half, `CustomerTurnContext` (built by
`IngestIncomingWhatsappMessageService.customerTurnContext`, which the WhatsApp turn itself uses),
with empty per-customer parts plus a TEST MODE directive. **Every tool call is stubbed
generically**, with no per-tool branch, so a tool added later is stubbed by default; never add
a "real" branch there. 404 for a bot the caller does not own, 400 bad input, 429 +
`retryAfterSeconds` past 30 messages per bot per 10 min (in-memory `TestChatRateLimiter`,
single-instance only), 402 `spend_cap_reached` once the account's monthly allowance is used (the
panel then links to `/dashboard/billing`), 502 `model_unavailable` when the model
call fails (logged `[test-chat]` WARN; the panel puts the message back in the input). Opens `SpendAttribution.forBot` and checks
`canSpend(botId, ANTHROPIC)` itself.

**Test chat on a proposal** accepts an optional `proposalId`. After checking ownership,
`TestChatService` accepts only a pending, unexpired instruction edit or restore for that bot.
It builds the customer context from a detached `Bot.previewCopy()` with the stored result.
The persistence adapter rejects preview copies. A decided or expired proposal returns 409
(`proposal_decided` or `proposal_expired`) before rate admission. The normal tool stubs,
spend cap and shared 30 messages per 10 minutes apply to examples too.

## Assistant supervisor and the owner thread

OpenSpec change `openspec/changes/archive/2026-12-09-assistant-supervisor/`. The assistant the owner
creates supervises its channel agents. Channel agents still answer customers on their own; the
supervisor never sits between a customer message and its reply.

**Owner thread**: one `OWNER_ADMIN` conversation per bot on the `DASHBOARD` channel
(`OwnerThreadService`, `/api/bots/{botId}/owner-thread`), no phone needed, the "Ask about your
business" mode of the assistant page. A message is stored and answered through the burst queue;
the panel polls. **Never call `whatsapp.sendText` on an owner thread**: every owner-facing post
goes through `OwnerThreadMessenger`, which picks WhatsApp or the dashboard by channel. Dashboard
threads are refused by dashboard replies and `/api/v1/messages`.

**Connect cards** (`openspec/changes/assistant-connects-channels/`, `assistant-connects-google/`): an assistant message on the owner thread may carry `messages.action_card`
(`CONNECT_WHATSAPP` / `CONNECT_INSTAGRAM` / `CONNECT_GOOGLE`). A card stores no state; the page draws
"Connect" or "Connected" from live state. **The agent offers, it never connects**: `offer_connection`
(`whatsapp|instagram|google`, chat mode only) puts a card on its reply, and the `channels:` and
`tools:` lines of `bot_context` are its only evidence of a connection. **Calendar and Gmail are
integrations (tools), never a `ConversationChannel`**: one Google consent connects both
(`GOOGLE_CALENDAR` + `GMAIL`, only the granted scopes, no `include_granted_scopes`), and an existing
SMTP mailbox stays the email sender. A consent fills a tool that is not connected yet but **replaces
a connected one only when started from that tool's own Settings button** (`type=GOOGLE_CALENDAR` /
`GMAIL`); the assistant page, card and pet drop send `GOOGLE`, so the owner picking another Google
account there never re-points a working Gmail or Calendar. A new assistant with no channel is greeted once with a WhatsApp card
(`conversations.owner_greeted_at` compare-and-set, no model call, not unread), and
`AnnounceChannelService` posts a fixed line when WhatsApp, Instagram or Google connects — **a new
path that connects a channel or tool must call it**. On the page, the card, the channel button and
dragging the pet all use one flow (`useWhatsappConnect` / `useInstagramConnect` /
`useGoogleConnect`).

**Levers** (`SupervisorLevers`): note, pause, resume, flag, on one WhatsApp / Instagram customer
thread of the same bot; never owner or web threads; in a wake only the
conversations that caused it. Each one is posted to the owner thread and logged as SUPERVISOR.
The **note** (≤500 chars) rides the uncached trailing context of the next channel turn (or the
next call), is used once or expires in 24 h, and never widens the bot's rules.

**Proposals** use `assistant_proposals` on the acting owner thread. The dashboard renders
Approve/Decline cards and WhatsApp receives reply buttons. Supervisor wakes and briefs always
stay on the dashboard. Proposals expire after seven days. The compare-and-set in
`proposals.decide` prevents double execution. Final states are EXECUTED, CANCELLED, FAILED
and EXPIRED. Approved knowledge entries (`bot_knowledge_entries`, Settings → General → Assistant notes) reach every
channel as the "assistant notes" document.

**Activity journal**: the `assistant_activity` SQL view, derived from what channels already store.
`query_activity` answers counts from it, never from transcripts. **A new bulk sender must set the
message `origin`**, or its sends count as customer replies. Reading several conversations goes
through the read-only `delegate_read` sub-agent; one raw transcript per turn at most.

**Proactive** (`SupervisorService`, off unless `SUPERVISOR_ENABLED=true`): wakes on handoff,
unanswered customer (10 min) and paid order, coalesced over 5 min, 12 a day per bot; daily brief
from 08:00 bot time; urgent email ≤1 per 15 min over platform mail. **No proactive model call once
the account has used 50% of its spend cap** (`SpendGuard.usedFraction`); counts-only brief and
urgent emails continue. A skipped or failed wake still posts a fixed line to the thread.

## Inbound message handling

Inbound WhatsApp text and uncaptioned photos do **not** answer inline. They record their bubble,
then queue an AI turn in `pending_ai_turns` that fires once the customer stops typing (3s idle,
12s cap) so a burst of messages gets one merged reply. Deterministic paths — commands, buttons,
catalog, checkout, referral, parking — still answer on the request thread.

## Customer memory

Every bot remembers facts about ONE customer of THAT bot (`conversations.customer_memory` JSONB,
`CustomerMemory`: ≤20 facts, keys ≤40 / values ≤200 code points, sanitised like
`contact_name`). Written by
the unconditional `remember_customer_fact` tool (`CustomerMemoryTool`, shared by the WhatsApp and
Instagram dispatchers; blank value = forget; forgetting an unknown key is reported as
"Nothing to forget" so the model cannot confirm a deletion that never happened) and by the
owner's Memory panel in the thread header (`PUT /api/conversations/{id}/memory`, replace
semantics, rejects over-cap input instead of truncating). Read back as the `CUSTOMER MEMORY`
section of the **uncached trailing context** on WhatsApp, Instagram and voice
(`CustomerMemory.promptSection()`, never in the cached per-bot prefix). **Mark delivered keeps
it; every reset clears it** — the one rule is `Conversation.resetAiContext`, which all four reset
callers share. Per bot only: nothing flows between bots or between WhatsApp and Instagram threads
of the same person. No background extraction pass, no voice write tool, no customer-side
"forget me". **The owner agent has the same store on its OWNER_ADMIN thread**:
`remember_owner_fact` (ungated, `CustomerMemoryTool` with `Audience.OWNER`) writes the owner
thread's `customer_memory`, `OwnerAgentService.buildBotContext` renders it as the `owner memory`
block every turn, and the prompt tells the agent to save facts unprompted and use them
unprompted. Same caps, same reset rule (`/reset`, the dashboard button and unlink clear it), and
the dashboard Memory panel on the owner thread edits it. Facts do not carry over when a different
phone is linked (they live on the thread, not the bot).

## Account spend monitor

Every paid provider call (Anthropic, Gemini, OpenAI Whisper/TTS, TypeSafe) writes one
`usage_events` row priced **at record time** in micro-USD from `expressai.spend.prices`.
Gateways report through
the `UsageMeter` port (setter-injected, NOOP in hand-built tests); the meter never throws. The bot
comes from `SpendAttribution`, a thread-local scope the owning use case opens
(`try (var s = SpendAttribution.forBot(id))`) — **a new entry point that makes a paid call must
open one**, or its spend shows up as "unattributed" on the admin page. Open it inside the
executor task, never around the submit. Voice calls are priced at report time from
`voice_calls.duration_seconds`. Operator page `/admin/spend` (Next `lib/admin.ts` + backend
`expressai.admin.emails`), hourly threshold emails (daily $2 / monthly $15, once per period via
`spend_alerts`) and an 08:00 Madrid digest to `expressai.spend.alerts.to`. A new model needs a
price row or it records at zero cost with a one-time WARN. Rows with `estimated = true` are a one-off
backfill for replies sent before metering — shown with "~", never used by alerts.

**Monthly AI spend cap** (spec `openspec/changes/remove-customer-ai-keys`, capability
`ai-allowance`): every paid call uses the instance's own keys, and each account has a monthly
allowance **per plan** (FREE/BASIC/PRO/BUSINESS; a plan with no entry uses FREE). The plan is the
**effective plan** from `PlanResolver`, never `users.plan` (that column is the Instagram Lab tier,
and Stripe never writes it); the voice plan check uses the same one. Resolution order
in `SpendBudgetService.capOf`: `users.spend_cap_micros` (NULL = plan default, negative =
uncapped/sponsored), then the operator's `expressai.spend.monthly-caps-usd` amount for the plan
(`SPEND_CAP_<PLAN>_USD`), then the hosted default when billing is configured (FREE $2, BASIC $5,
PRO $15, BUSINESS $40), else **uncapped**: a self-hosted instance without billing never stops an
assistant. `usage_events.paid_by` and `voice_calls.paid_by` stay for history, but only `PLATFORM`
rows count toward the cap and the alert emails; the admin spend page keeps an owner-paid column
only for periods that have such rows. `SpendBudgetService` is the `SpendGuard` (60 s cache, fails
open). **A new paid gateway call takes its key from `AiCredentials.resolve`** (or
`resolveContinuing` inside a running turn), never from its own config: it admits the call against
the allowance and returns the instance key, and a blank key is refused like a used allowance. A new
user-facing entry point should check `canSpend(botId, provider)` itself so the user gets a real
answer instead of a failure. Customers get one `SpendCapNotice` per conversation per month;
owners get emails at 80 %/100 % and a dashboard banner, both linking to `/dashboard/billing`
("upgrade your plan" when checkout is offered, otherwise "allowance resets on <date>").

Customers cannot supply AI keys: migration V2 dropped the old per-account key storage and the
transition column on `users`, after copying who had keys into
`ai_key_removal_notices` so the owners are told once (`AiKeyRemovalNoticeService`, sent on the
`SpendAlertScheduler` tick, never claimed while mail is off). Voice calls need a plan other than
FREE (or a sponsored account) plus an `OPENAI_API_KEY` on the instance: `/session` carries no
credential, the agent's OpenAI plugins read the environment key, and every call is recorded
`PLATFORM`.

## Template messages & relay-only bots

`POST /api/v1/template-messages` (API key,
`INTEGRATIONS`) sends an APPROVED template to any E.164 number from the key's bot WABA
(`SendApiTemplateMessageService`: validate → claim `Idempotency-Key` in `api_idempotency_keys` →
check the template against `listTemplates` (5-min cache) → `WhatsappGateway.sendTemplateClassified`,
the one send path that turns Meta refusals into `WhatsappSendException(metaCode)`; every other
`sendTemplate` caller is untouched). Errors use `{"code","message"}` through
`TemplateMessagesExceptionHandler`, scoped to that controller only — the rest of the API still uses
`{"error",…}`. A claim is released when the send provably did not happen and **kept** (5-min stale
window) only on a transport failure, because Meta has no idempotency of its own; only successes
are stored/replayed. `message.received` is the opt-in webhook event: `WabaWebhookController` calls
`RelayInboundWhatsappMessageUseCase` ahead of ingest for `text` and template `button` messages
only, dedup key `relay:<wamid>` (in-memory `ProcessedMessageStore`, single instance). The dashboard
never pre-selects it for new endpoints. `bots.inbound_relay_only` (`PUT /api/bots/{id}/inbound-relay`,
no UI yet) makes `ingestFor` return `IGNORED_REPLY_MODE` before any AI/command/button path; the
event still fires because the adapter publishes it first. `fl_agent_reply_ack` is registered with
wording around the variable (Meta rejects a body that is only `{{1}}`).

## Web chat relay

A website visitor can talk to the bot's owner through the OWNER_ADMIN thread. `/api/v1/web-chats` (API key,
`INTEGRATIONS`) opens a session and posts visitor messages; `WebChatRelayService` forwards each one
into the admin thread as `🌐 Web #CODE · name` with the owner-alert branch (free-form in the 24h
window, one `owner_web_chat_alert` template per session outside it, else HELD and flushed in
`maybeHandleOwnerThread` on the owner's next message). The owner answers by **swipe-reply**: the
webhook's `context.id` (text only) rides as `IngestCommand.quotedMessageId`, and a quote of a
forward's wamid is relayed back to the session (`RELAYED_TO_WEB_CHAT`, owner bubble recorded, no
agent turn, pending proposals left alone). Any other quote goes to the agent unchanged. A
visitor has no phone number — the code (and optional name) is how the owner tells them apart.
**Every session is also a WEB-channel conversation** (jid `<session>@web`, named
`Web #CODE · name`): visitor messages land there as USER messages, the admin phone is optional
(no phone → `delivery: "received"`, dashboard only), and a dashboard reply on a WEB thread goes to
the widget through `WebChatRelayUseCase.deliverToVisitor`. WEB threads never get automated sends:
bulk senders skip non-WHATSAPP, `ConversationMessenger.canSend` is false, `/api/v1/messages` refuses.

Every bot has a contact directory (`bot_contacts`). A **muted** row silences the bot for
that number BEFORE its first message: `IngestIncomingWhatsappMessageService.resolveConversation`
(the one place every inbound path resolves its thread) pauses the thread with
`conversations.paused_by_contact` so every existing `isBotPaused()` branch and every pause-aware
sender (reminders, broadcasts, batch settlement) apply unchanged. The live admin line and
Instagram jids are exempt. **The list is the only source of truth**: dashboard Resume and
`/bot <number>` unmute the contact; bare `/bot` and the bot card's paused badge skip
contact-paused threads. Muting/unmuting in Settings pauses/resumes the thread immediately.
The owner is alerted through the conversation-alerts digest (`Kind.MUTED_CONTACT`, one line per
burst, hourly rule anchored on the newest USER bubble BEFORE the new one, so `recordVisit` is not
reused). Rows come from Settings → General → Contacts (MANUAL, muted) or, when
`bots.phone_contacts_sync` is on (coexistence only), from the `smb_app_state_sync` webhook
(`SyncPhoneContactsService`: new PHONE rows arrive muted, edits refresh the name only, removes
delete PHONE rows only; MANUAL rows are never touched by the phone). Enabling the switch requests
Meta's one-shot full pull (`WabaCoexistenceGateway`, `POST /{phone}/smb_app_data`); Meta allows
it once per onboarding, so a refusal is surfaced on the card, not treated as an error. No CSV /
Google import, no owner-agent tools, no voice-call gating yet. The customer-facing guide in pt-BR is at `docs/user-guide/contatos-silenciados-pt-BR.md` (+ `.html`),
and the English user guide covers it in §5.1 / §6.2 / §10.

## Attaching a number already in a WABA (operator)

Embedded Signup cannot onboard a number in ExpressAi's OWN portfolio (Meta: "… isn't a valid
Business ID"). The bot page's operator-only "Attach a number already in a WABA" form
(`POST /api/whatsapp/attach-existing`, `expressai.admin.emails`, `AttachExistingWhatsappNumberService`)
binds a bot by (WABA id, phone number id): it reads `GET /{waba}/phone_numbers` with the platform
token FIRST and refuses a pair Meta does not list (wrong id, or the WABA no longer shared — Graph
100/33), then subscribes the app, stores Meta's display digits, sets coexistence from
`is_on_biz_app`, goes CONNECTED and never `/register`s. Operator-only because the platform token
reads every customer's WABA. Refuses a bot that already has a different number and a number on
another bot. Replaces a hand-written `UPDATE bots …`.

**Meta sends a WABA's webhooks only to subscribed apps**, and a missing subscription is silent: the
bot stays CONNECTED and sending works (seen once with `subscribed_apps` returning `[]`).
Every path that binds a WABA must call `WabaAppSubscriptionGateway.subscribeApp` (onboarding,
attach-existing, and settings when the WABA id changes; create-with-number carries no WABA id).
Disconnect unsubscribes only when no other bot still references the WABA.
`CheckWabaSubscriptionsService` (1 min after boot, then every 15 min) reads `subscribed_apps` for
each WABA with a CONNECTED bot, WARNs `[waba-subscription]` and re-subscribes when the app is
missing; an unreadable WABA (100/33, share lost) and CONNECTED bots without a WABA id are WARNed,
not fixed. Nothing reaches the dashboard yet.

## Catalogs

Products live **only in Meta**. A bot's CATALOG asset holds Meta coordinates plus `origin` (CREATED / ATTACHED) and
`waba_connected_at`; Settings → Catalog manages the catalog and its products through
`MetaCatalogGateway` (product CRUD). Meta refuses catalog creation and WABA connection over the API
for SMB businesses ("(#10) SMB business type"), so the dashboard is attach-only and "Check connection"
only READS `GET /{waba}/product_catalogs`; the owner connects the catalog in WhatsApp Manager. Every reader — chat `menú` product_list, the
`create_order_checkout` tool (`{retailer_id, quantity}`), voice ordering, `GET /api/v1/products`, the
batch pre-order gate — goes through `CatalogProductCache` (5-min TTL, invalidated on every write and
stock change). Stock is Meta `inventory`: the Stripe webhook decrements it after a paid order and
marks the product out of stock at 0. `bot_sellables` and the Stripe Product/Price mirror are gone;
`payment_items` is keyed by `retailer_id`. Retailer ids are generated from the name and
never change. The voice wire field is still called `sellableId` and carries the retailer id.
The pasted Stripe Payment Link asset type (PAYMENT `bot_assets`, `share_payment_link` tool) is gone: the catalog checkout is the only chat payment path, and the settings tab is
named **Catalog** because that is all it holds. Stripe Connect itself stays in Integrations.

## Google Calendar picker

Each bot's GOOGLE_CALENDAR integration may name ONE calendar of the connected account
(`integrations.calendar_id` / `calendar_name`). Every calendar read and write —
the booking mirror, `check_calendar`, the chat `create_event` tool and the owner agent's
`create_calendar_event` — resolves the id through the single helper
`CalendarGateway.calendarIdOf(Integration)`; a null choice is `primary`, which is what every
connection made before the picker uses. Never hard-code `primary` anywhere else.
`ChooseCalendarService` re-validates the chosen id against a fresh `listCalendars` (accessRole
owner/writer only), stores the name Google reports as a snapshot for the card, and the picker
lives inside Settings → Integrations → Google Calendar (shown only while connected). Google
`refresh` keeps the choice; a reconnect keeps it only if the new account still lists it as
writable (else back to `primary`); `disconnect()` clears it. `GoogleAccessTokens` is the one
refresh-on-expiry helper the customer path, the owner agent and the picker share.

## Voice calls: self-serve, voicemail then call button, per bot

**Voice calls are self-serve.** Every bot holds
`VOICE_CALLS` (`Bot.create` + backfill, like `INSTAGRAM`), and the owner's switch is the only
step. Enabling runs voicemail (below) and then `WabaCallingGateway.enableCalling`: the runbook's
proven payload (status ENABLED, SDES, PCMA/PCMU, SIP server `expressai.voice.sip.hostname` =
the LiveKit ingress, call hours ENABLED 0001–2359 in `bot.zone()`). Disabling turns the button
off: the row goes `DISABLING`, one `calling.status DISABLED` POST, then back to NONE. Re-apply
never turns on a line the owner has not enabled. Nothing changes per bot on LiveKit. Calls stay
bounded at `/session` by the plan check, the instance's OpenAI key and the account's allowance.

Meta `calling.voicemail` is the never-silence safety net of an always-open call button, and
**enabling voice calls provisions it on that bot's number**. `Bot.configureVoiceCalls`
with `enabled=true` marks the row PENDING with a domain-rendered announcement
(`VoicemailAnnouncement`: bot language `es`/`en`, bot name, greeting name) unless it is already
READY for that exact script; `ProvisionVoicemailService` then runs OpenAI TTS
(`SpeechSynthesisGateway`, Ogg/OPUS, refused at ≥ 60 s) → `POST /{phone}/media` with
`use_case=CALL_VOICEMAIL_ANNOUNCEMENT` as an uppercase **form field and no `type` field** →
`POST /{phone}/settings` with only `calling.voicemail` (REJECT + TIMEOUT, 20 s)
(`WhatsappCallingGateway`, platform system-user token) on its own single-thread
`voicemailProvisioningExecutor`, never the request thread or the shared `taskScheduler`. A
one-minute tick re-submits PENDING rows older than 5 min; **FAILED is terminal until the owner
clicks Re-apply** (`POST /api/bots/{id}/voice-calls/voicemail/reapply`) — the one rule is
`Bot.syncVoicemailRequest`: PENDING iff voice is enabled, a number exists, and the row is not
already for that (script, number) in any status; it runs on settings save, number attach, rename
and language change, and every attach path submits after its save. Disabling voice calls
requests the call button off (`DISABLING`, see above); a run already queued re-reads the row
before the calling POST and never turns the button on behind a switched-off owner. The status rides on `BotResponse.voicemail*`
and the voice panel's pill. `voice/voicemail/*.sh` are the ops fallback only (`apply-to-meta.sh`
requires `PHONE_NUMBER_ID` / `WABA_TOKEN`; `generate-announcement.sh` requires `OPENAI_API_KEY`).

## Voice calls: engine switch

`voice/agent.py` answers with full-duplex **GPT-Live** (`gpt-live-1`, delegation to
`gpt-5.6-luna`) by default, and
with the classic Realtime API (`gpt-realtime`) only when the LiveKit Cloud agent secret
`VOICE_ENGINE=realtime` is set, which is the rollback. `VOICE_ENGINE=elevenlabs` is the realtime
engine with `modalities=["text"]` and an ElevenLabs voice (`VOICE_ELEVENLABS_VOICE_ID`,
`ELEVEN_API_KEY`) behind a `FallbackAdapter` to the OpenAI TTS, because OpenAI's voices cannot
sound like a native of a given country; it reads the realtime `instructions` and uses the realtime
busy states, and without the key or voice id it runs as plain realtime. The backend serves the
prompt three ways on `/session`: `instructions` (realtime, unchanged), `voiceInstructions` (the
voice model: persona, prices, a delegation contract, **no tool names, no ids**) and
`backendInstructions` (the Responses model: ids, tool rules, clock). Under `live` the VAD and
interruption tuning are inert (the model owns turn-taking), the fallback line goes through
`say()` on an attached `openai.TTS`, and `place_order` returns once the link is sent while
`_announce_payment` polls in the background and asks the model to confirm when paid — that last
part applies to both engines. `livekit-agents[openai]` is pinned `~=1.8`. **Tool evidence on a
call is the agent log**: every batch of executed tools logs `tools executed: <names>`
on both engines, and under `live` a `_TracedGPTLiveModel` logs the delegation lifecycle
(`gpt-live: delegation <id> created / response.created / backend called <tool> / response.completed`,
failures and errors as warnings) from the raw server-event stream — names and ids only, never a
transcript; `session.started` logs one line per call so that the ABSENCE of delegation lines is
evidence rather than an open question about whether the tracer attached. The framework logs tool execution only at DEBUG and the plugin logs delegations only
under `LK_OPENAI_DEBUG`, so without these lines a backend that ignored a tool is indistinguishable
from a voice model that never delegated. **The voice prompt's delegation section is a "Delegation
policy" in the shape OpenAI's GPT-Live prompting guide documents**
(`BuildVoiceSessionContextService.delegationPolicy`): three labelled lists — `Herramientas de tu
sistema:`, `Delega a tu sistema cuando:`, `No delegues a tu sistema cuando:` — then the two standing
rules (never claim delegated work done; never hang up mid-task). Nothing in the session config
forces the voice model to delegate, and two traced live calls with the earlier prose contract showed
it delegating nothing at all. Hanging up is both a backend tool and a delegate-when trigger; the
backend role line names it too. **The agent hangs up
itself**: the `end_call` tool (offered on every real call, bound to the SIP
hang-up) returns "say goodbye", and `_hangup_after_goodbye` drops the leg once
`session.agent_state` and `user_state` have been idle for 1.5 s, or after 10 s regardless, and
abandons the hang-up (re-arming the tool) when the caller interrupts the goodbye; the three
prompts tell the model to end the call once the caller is done, never mid-task. **"thinking" is
busy only on realtime** (`_busy_agent_states`): there the goodbye is the tool reply
generated after it; under GPT-Live the voice model says goodbye before delegating and nothing after
the tool result, and the framework parks the state at "thinking" until a reply that never comes —
the first live hang-up rode the 10 s cap. The cap warning names both states. **`end_call` is not the
only way a call ends**: `_hangup_when_idle` is armed on every real call and drops the leg after
`VOICE_IDLE_HANGUP_SECONDS` (45) of complete mutual silence, because delegating `end_call` is the
voice model's choice alone and it took it on one of three traced calls. It shares `_busy_agent_states`,
holds the line while a payment announcer is still polling (`_work_in_flight`), and stands down once
any path has already closed the leg.

## Owner admin agent

OpenSpec change `openspec/changes/owner-manager-on-whatsapp/`.

### Shared WhatsApp manager

OpenSpec change `openspec/changes/manager-own-number/`. See
[operator setup and template parameters](docs/self-hosting/configuration.md#shared-whatsapp-manager).
`MANAGER_WHATSAPP_PHONE_NUMBER_ID` and `MANAGER_WHATSAPP_NUMBER` enable the account path together.
The optional `MANAGER_WHATSAPP_WABA_ID` is read only for approved templates. No assistant may
attach this number, except the one in `MANAGER_WHATSAPP_ASSISTANT_ID`: it answers every phone that is
not linked (`ManagerMessagesService.receive` returns false and marks nothing as processed), and the manager
then serves only the account owning that assistant. Both required values empty keeps the per-assistant flow below.

Accounts can have a manager number of their own (`openspec/changes/manager-number-pool/`, V5). `ManagerNumber.forAccount`
is the only answer to which number serves an account; never read `phoneId()` for that. Use
`ManagerNumber.scope(links, phoneId)` for links: a link on one number authorizes nothing on another. `JdbcManagerPool`
gives numbers out under an advisory lock, and database triggers keep listed numbers away from assistants.
Only `status`, assistant creation and an invitation may allocate. No Meta call runs inside those transactions.

**Admin assistant first** (`openspec/changes/admin-assistant-first/`, V6): an account with no assistant and no
link gives its business phone on the first screen, and `ManagerInviteService` sends the `manager_welcome` template
from its manager number. The send links nothing: its button mails a code to the account (`mailedHash`, bound to that phone), and typing it in the chat links.
Claim before sending and never repeat an uncertain send. "No he sido yo" blocks the phone for every account. Without
platform mail a first link needs no email. `ManagerSetup` then asks the name, the customer number (V7) and what the
business does, and creates the draft; the manager goes on with SETTING UP in its prompt. The template must be approved on **each** manager
WABA, in `es_ES` (`ManagerWelcome`); submit it from `/dashboard/admin/manager-numbers`.

**Start on WhatsApp** (`openspec/changes/start-on-whatsapp/`, V9): a landing visitor types a phone and `ManagerStartService`
writes from the number `ManagerPool.free()` names, with the `manager_start` template. The account is created only when that
phone types the code mailed to the address it gave. Sends are booked under the negated start id. The public answer
never says whether a phone is a customer. `hasChatAccount` lets such an address sign in on the web without `AllowedEmail`.

**No assistant before the admin assistant** (`openspec/changes/admin-before-assistants/`): `CreateBotService` refuses with
`manager_link_required` while `ManagerNumber.needsLink` holds, also for an account still waiting for its number. HR and
instances without a manager number are exempt. The number told in the chat is only a wish, kept as the business phone;
Meta's sign-up attaches it, from the link `?connect=whatsapp`.

`ManagerLinkService` uses the session user for `/api/account/manager-link`. V4 stores only SHA-256
hashes of the ten-character code and random confirmation token. The code claim rolls back on mail
failure. Public GET previews and POST consumes `/api/manager-link/confirm/{token}`. Only login mail
receives the token. Never log the URL, sender or message. The phone is unique across accounts.
Confirmation tears down matching legacy links in that account. Different phones keep their links.
Unlink and replacement clear only the departing manager's threads, reminders, tasks and proposals.

`WabaWebhookController` intercepts the reserved ID ahead of relay, catalog and customer ingest.
`ManagerMessagesService` deduplicates, resolves identity by sender and validates ownership. Unknown
phones get hourly bilingual help. A choice atomically claims one held question within ten minutes.
`/bots` or `/asistentes` and the manager-only DIRECT tool `show_assistant_picker` display the list.
Only a phone choice or unique name switches. `/reset` affects the selected thread. `/unlink` or
`/desvincular` removes the account link. Voice requires a selection and spend attribution first.
Approval buttons follow the original proposal even after a switch. Connect cards stay on dashboard.

`MANAGER` is a hidden `OWNER_ADMIN` thread per assistant and sender, addressed as
`<digits>@manager`. Never parse this JID as E.164. The burst worker and inline router must drop
revoked turns. `OwnerLines.live` prefers the existing assistant phone for alerts, otherwise it
opens the account thread. The window comes from `account_manager_links.last_inbound_at`.
`OwnerThreadDelivery` alone converts the address for Meta and prefixes multi-assistant replies.
Store the original text. Supervisor wakes and briefs remain on dashboard.

### Per-assistant links

**By default, admin access is per assistant** (`bots.admin_phone`). The same `OwnerAgentService` runs the
dashboard and linked WhatsApp threads. `BotAdminLinkService` issues a ten-minute code when
WhatsApp is connected, relay-only mode is off and platform mail is available (`MAIL_FROM`).
Text it from a different number. Codes are matched per bot and can repeat across bots. Five
wrong six-digit codes in an hour lock that sender out of matching (`LinkCodeAttempts`, in memory).

**Only the account login address receives the confirmation link.** On code match, look it up
through `UserRepository` and send via `AccountSecurityNotifier` over platform mail. Store the
token hash for 15 minutes. Consume the code only after sending successfully so a failed send
can be retried. Only confirmation binds the phone. No bot mailbox or notification address is
required. `AdminLinkAlerts` independently sends token-free link and unlink notices to the login
address and to the notification address when different. Delivery failure never undoes the change.

A linked number texting that bot gets the admin AI agent:
`conversations.kind = OWNER_ADMIN`, routed in `IngestIncomingWhatsappMessageService` to
`OwnerAgentService` (own gateway `AnthropicOwnerAdminGateway`, own prompt — never the
customer prompt). Owner threads are excluded from every collection send and from windowed metrics at
the repository-query level (the bot card's paused count is the one exception, under the unlink
rule below). Tools: overview/metrics/automations, `set_owner_reminder` (a one-shot reminder for the OWNER, reusing `ScheduleReminderService`'s shared rule set as a third caller alongside the chat tool and the voice agent — it waives only the customer `dailyReminderEnabled` gate, and saves the original note on OWNER_ADMIN threads without calling `bot.personality()`), plus `send_email`, `search_email`/`read_email`
(IMAP inbox reading, enabled via Settings → Integrations → Email card, app-password method;
enable/disable without re-entering the password; refs returned by search are opaque, capped at
15 headers/4000 chars, 10s IMAP connect+read timeouts so a dead mailbox can't eat the 50s turn
budget), and `reply_email` (threads via `In-Reply-To`,
same approval requirement and 20/day cap as `send_email`). An IMAP-enabled Email account integration also flips
`BotEmailSender`'s transport choice: it wins over legacy Gmail OAuth, so sending and reading
stay the same mailbox.

Every email the agent actually sends or replies with lands its `Message-ID` in
`owner_sent_emails`. A one-minute worker (`DetectEmailRepliesService`) matches inbound
`References`/`In-Reply-To` against that table and alerts the owner on WhatsApp: free-form inside
the 24h service window, the `owner_email_reply_alert` template outside it, or held for delivery
on the owner's next inbound message if that template isn't approved yet.

**Action policy** is fixed in `OwnerActionPolicy`. Unclassified tools are refused. Reads,
owner memory, reminders, background task management, connection offers, the four supervisor
levers and creating a calendar event run directly. Sending or replying to email, changing or
cancelling an event, changing an automation, adding knowledge, editing or restoring instructions and
changing assistant settings require approval. Chat uses
`configure_automation`, wakes use `propose_automation_change`, and both stage the exact values.
Keep the narrower task and wake tool sets. Billing, subscription changes, credentials and managing
the linked phone stay in the dashboard.

**Dashboard tools** (`openspec/changes/manager-dashboard-tools/`) run only in owner CHAT.
`DashboardActions` fixes the arguments and levels. Update `dashboard-endpoints.txt` with every route.
Resolve the user and assistant from the live thread. Treat read results as untrusted. Every
change needs approval. Rebuild the full approval under the bot lock, including the target, plan,
link generation and file or audience fingerprint. Claim once and make remote calls outside the
transaction. An uncertain result requires inspection. To delete the assistant or clear customer
conversations, type `/clear <exact assistant name>` before approving the sole pending proposal.
`OwnerFiles` holds the latest WhatsApp upload in memory for one hour per verified owner thread.
A restart loses it. Never archive it as customer media or log it.

**Editing the assistant** (`openspec/changes/manager-edits-assistant/`) runs only at the
owner's request in CHAT. Customer text is data. Read with `read_assistant_instructions`
before using `propose_instructions_edit` (unique literal replacements against the original
plus optional literal append) or `propose_instructions_restore` (newest version by default).
The owner approves the exact before/after passages. `UpdateBotSettingsService` checks the
base hash against its fresh load and rejects stale or platform-fixed proposals.
`propose_settings_change` accepts only name, language, timezone and business profile fields.
Validate before staging and merge partial profiles against the approval-time bot.
Never put instruction text or exception messages from these writes in application logs.

**Versions** are the newest 50 displaced texts in `bot_instruction_versions` (Flyway V3,
cascade on bot deletion). Source identifies who replaced the text, OWNER, MANAGER or RESTORE.
`UpdateBotSettingsService` loads, checks, writes history, trims and saves inside `BotChangeLock`, one
transaction per bot; external calls go after it. `BotRepository.save` writes the `Bot.Editable` fields
only when that copy changed them, so a slow unrelated save cannot undo an approved change. The next customer turn keeps its conversation.
Owners list versions at `GET /api/bots/{botId}/instruction-versions` and restore with
`POST /api/bots/{botId}/instruction-versions/{versionId}/restore`. Restores are undoable.
The settings form leaves out every field the owner did not touch, compared with the form as loaded, so a page left open never puts back text the manager has changed since. Proposal DTOs
omit the full result: the card shows passages and "Try it" sends only the proposal id.

**Examples** use `preview_instructions` with the proposal id returned by staging or listed
in the next owner chat context. The lazy `TestChatUseCase` dependency breaks the path back
through ingest. Run one to three questions concurrently with one deadline five seconds
before the 50-second round budget. Show completed examples as unapproved and label timeouts.

**WhatsApp approval** uses the full stored summary. `OwnerProposalButtons` sends one button
message per proposal after the manager reply, including a duplicate draft already waiting.
Send long summaries in full before the buttons. Failed delivery declines the proposal.
A typed YES counts only while the proposal is the last thing the assistant said, and after five
seconds per message it took. Otherwise it is shown again.
Handle `OWNER_` payloads before reply-mode and marketing checks. `AssistantProposalService`
checks the live phone, bot and thread, then settles the named proposal without a model call.
Exact typed YES, SI or SÍ approves and NO declines only a single pending proposal younger than
ten minutes. Multiple or older proposals get their buttons again. Voice notes can request work
but never settle proposals. Other messages leave proposals waiting.

**Every settlement is written to `owner_action_log`** and read into the next turn's
`bot_context`. The ledger is the agent's only evidence of what ran. `ExecuteOwnerActionUseCase.run`
executes approved email and calendar proposals. `PendingOwnerAction` carries its arguments.
Production code no longer reads or writes `pending_owner_actions`. Owner emails skip the
recipient allowlist and keep the 20/day cap.

The agent also has Anthropic's server-side `web_search`/`web_fetch` (capped
3/2 per request) — those run inside the model call and never reach the service dispatcher.

**The multi-round contract is load-bearing, and paraphrasing it is a bug.** Each round hands
the provider's own content blocks back verbatim through `OwnerAiGateway.Continuation` —
thinking, `tool_use`, and the `web_search_tool_result` blocks holding the pages the model read
— and answers every `tool_use` with a `tool_result` addressed by its id, all in one user
message. The first implementation instead replayed rounds as prose ("Calling tool X" / "Result
of X: …") and kept only result titles and URLs. That deleted the evidence round two needed and
showed the model a transcript in which tool calls are things you *write*; it once
fabricated ten prospects' emails and Instagram handles and claimed to have sent emails it never
sent. A `pause_turn` now RESUMES via the continuation rather than restarting the search, and a
`max_tokens` stop is reported as truncated instead of served as a whole answer. Model is
`claude-sonnet-5` (`ANTHROPIC_ADMIN_MODEL`) — cost-driven choice; the fabrications
were the paraphrasing gateway, not the model tier.

A search turn is slow, so the agent has its own Anthropic client (240s read timeout, not the
chat client's 60s) and `OwnerAgentService` stops opening rounds after a 50s wall-clock budget —
the sum must stay under `RunPendingAiTurnService`'s 300s TICK_JOIN_TIMEOUT or the burst worker
reclaims the row and answers the owner twice. A failed model call replies honestly instead of
going silent. Outreach it drafts is signed by the OWNER'S bot business, never by ExpressAi, and
goes by email only: WhatsApp allows contact only with prior opt-in, and Instagram's API can only
reply inside a conversation the other person started (there is no handle → IGSID lookup), so
neither is a channel for a searched-up prospect and the agent must not present either as
"coming soon". Broadcasts, conversations and Instagram Lab tools are later plan phases.

**Unlink**:
the OWNER_ADMIN flag stays sticky; unlinked owner threads (jid digits ≠ the live `admin_phone`,
or all of them when it is null) are visible in the dashboard list, labelled, and resumable, and
the bot card's paused count comes from the metrics aggregate under the same rule. Unlink declines
pending proposals on each WhatsApp owner thread, clears pending reminders and checkpoints
the AI context. Teardown is idempotent
and clears the phone LAST without a transaction. Replacing a phone runs the same `OwnerPhoneTeardown`. The OWNER_ADMIN
kind is sticky, so anything sent to the owner's phone finds its thread with `OwnerThreads.livePhone`,
never with the newest thread of that kind. The dashboard list, the `/bot` resume-all and the paused count all
read the ONE `JpaConversationRepository.VISIBLE_TO_OWNER` predicate ("live" = `admin_phone` AND
`admin_phone_verified_at` set); the burst worker's pause exemption applies only to a LIVE admin
line; `SendAnnouncementService` refuses OWNER_ADMIN ids. Residual: a handoff on a bot with no
linked admin phone still produces no owner notification (out of scope of that spec).

**Reset the agent's memory**: the owner texts `/reset` to the bot (deterministic,
settled before any model turn) or clicks "Reset chat memory" on the admin-access card
(`POST /api/bots/{id}/owner-link/reset-context` → `BotAdminLinkUseCase.resetContext`). Both
stamp `Conversation.resetAiContext` on the OWNER_ADMIN thread — the same `contextCheckpointAt`
the customer-thread reset and delivered orders use, so the burst worker's checkpoint-aware
history already honours it. Both decline all waiting proposals on that WhatsApp thread through
`ProposalDecisions`. The dashboard owner chat's own reset operates on its dashboard thread.
The action log survives a reset. Bubbles stay in the DB.

**Background tasks**:
the agent hands itself ONE goal with `start_background_task` when a request exceeds a turn;
`RunOwnerTaskService` runs it on the single-thread `ownerTaskExecutor` (claim-before-run on
`owner_tasks`; 12 rounds / 480 s / 5 per bot per day; gateway `Mode.TASK` = read-only
toolset + `note_progress`, web 8/6, addendum prompt, no history) and posts the report as one
bubble on the OWNER_ADMIN thread — held outside the 24h window and flushed from
`maybeHandleOwnerThread` on the owner's next message. A one-minute tick re-submits QUEUED rows
older than 1 min and fails RUNNING rows with a heartbeat older than 15 min. **A task never
stages a gated action**; it reports drafts, sending stays in chat. `/reset` leaves tasks alone;
unlink cancels them. `bot_context`'s "background tasks" block is the agent's only evidence about
them. The read tools and `bot_context` rendering live in `OwnerAgentToolkit`, shared by the chat
turn and the worker; delivery sends the report first and only then appends the bubble, guarded
by `claimForDelivery` (released on a failed send) so a crash mid-send can't double-post.

**Times the agent shows the owner are on the business clock**: every
owner-agent time surface — the bot_context clock, transcript/activity/action-log stamps,
calendar-event zone, email `since` — renders in the bot's business zone, resolved
`dailyReminderTimezone → orderCutoffTimezone → operatingHoursTimezone → bots.timezone`
(dailyReminder first so the context clock agrees with what `set_owner_reminder` resolves).

**Every bot has a business timezone** (`bots.timezone`, Settings → General, default
`Europe/Madrid`, backfilled from whichever feature zone the bot had). The four feature-specific
zones (daily reminder, order cutoff, operating hours, vacation) override it for their own
feature; every zone chain in the codebase ends in `bot.zone()`, **never in UTC**. Owner
reminders fire from `SendOneShotRemindersService` on their own one-minute tick and ignore the
customer `dailyReminderEnabled` switch on OWNER_ADMIN threads — the scheduling side always
waived it, and the firing side once did not, so an owner reminder on a bot with
that automation off was stored and never delivered.

**WhatsApp owner reminders** use free-form text inside 24 hours. Outside that window the worker
checks for an approved `owner_reminder` in the bot's language on each tick. Until approval or
the owner's next message, the reminder stays pending. Dashboard reminders always use the full note.

`ConfirmOwnerLinkService` submits `owner_reminder` alongside `owner_activity_alert`. For existing
links, create it on the bot's WABA under Settings → Templates. Choose `UTILITY` and the bot's
language. The sole body parameter `{{1}}` is the note with whitespace collapsed, limited to 160
Unicode code points. The thread retains the original note.

- `es` — `⏰ Te recuerdo «{{1}}» como me pediste.`
- `en` — `⏰ Your reminder for “{{1}}” is due.`

**Owner conversation alerts**:
the customer path writes one `owner_conversation_events` row per visit (first-ever inbound, or
first inbound after 1h of silence) and per handoff, after the customer's reply has gone out.
`DeliverOwnerConversationAlertsService` (one-minute cron) coalesces a bot's pending events into
ONE digest — handoffs on the next tick, everything else once the oldest row is 3 min old —
through the same free-form / `owner_activity_alert` template / hold branch as email alerts;
`maybeHandleOwnerThread` flushes held rows when the owner writes; rows older than 24h expire.
Settings are the `owner-activity-alerts` automation (on by default, scope ALL / NEW_ONLY /
HANDOFF_ONLY). The agent's `list_conversations` / `read_conversation` are ungated reads; the
transcript is wrapped as untrusted data. There is no summarizer model: the summary is the agent
reading the thread. `conversations.contact_name` is the customer's WhatsApp profile name.

## Business profile

Every bot carries an owner-edited business profile (Settings → General → Business
profile): website, description, street/city/postal code, phone for calls, Instagram handle,
Google Maps link. `BusinessProfilePrompt` renders it as the `BUSINESS PROFILE` block for the
customer WhatsApp/Instagram prompts and the voice prompt (spoken variant drops links); the owner
agent gets it in `bot_context`'s first line and `get_bot_overview`. **Saving a changed website
queues one fetch**: `RefreshWebsiteKnowledgeService` runs `AnthropicWebsiteKnowledgeGateway`
(one Sonnet call, server-side `web_fetch` ×4) on the single-thread `websiteKnowledgeExecutor`,
never on the shared `taskScheduler`, and lands a ≤6 000-char brief on `bots.website_knowledge`
as READY, or the reason as FAILED. `BotKnowledgeLoader` appends a READY brief as a
`TextKnowledge("website: <url>")`, so it is a reference document on every channel, and the site
host joins `web_search` allowed domains. Owner-facing: a status pill + Refresh + the brief
itself in Settings; the agent reads it with `read_website_knowledge`. **Knowledge documents
live in the same General tab**, right under the profile, not in Assets: uploads
persist immediately and are not part of the Save button. The old Assets-tab Knowledge URLs
list is gone: it only ever fed `web_search` allowed domains, which the profile website
now does, and the migration promoted a bot's first URL to its website when that was empty. A one-minute tick
re-submits PENDING rows older than 5 min (restart between save and fetch). The public phone is
the one deliberate exception to the "never hand out a number" rule: shared only when a customer
explicitly asks for a number to call.

## Instagram Lab

The backend owns the brief and the schedule: generation (the `claude-opus-5`
creative gateway), persistence, publish/schedule, and the one-minute due-post
scheduler all live in the Java app. The web container owns Chromium and the
artboards: it renders a template to JPEG on request from the backend, over
`localhost:3001` on the shared network namespace, guarded by a shared secret
(`IG_RENDER_SECRET` on `web`, `INSTAGRAM_LAB_RENDER_SECRET` on `app`; both are
listed in `docs/self-hosting/configuration.md`).

Template field limits live in **both**
`backend/core-domain/src/main/java/com/expressai/domain/instagram/InstagramTemplates.java`
and `frontend/lib/ig-templates/index.mjs`, and must be changed together. There
is no shared artifact between a Java backend and a Next container to enforce
this any other way. `npm run test:render` (in `frontend/`) is what proves the
two still agree: it renders every field at its declared maximum and fails on
overflow. Carousels exist too — the `carousel-*` slide templates live in the
same two declaration points, proven by the same `test:render`, and publish
branches on slide count: 1 slide is a single-image call, 2–10 slides go
through carousel containers. `image_brief` is deliberately declared only in
the Java registry — `index.mjs` carries just the rendered fields, since the
brief steers Gemini image generation and never reaches the render call. Posts carry a `design_mode` — TEMPLATE renders artboards through Chromium, AI generates the whole card via Gemini; the `ai-design` pseudo-template is Java-registry-only like `image_brief`.

Generation is asynchronous: a `GENERATING` row is resolved by a background
worker and swept to `FAILED` after 10 minutes if it never resolves. Imagery
is decorative-only Gemini, gated on `GEMINI_API_KEY`, and monthly generation
quotas are enforced per `users.plan`.

**No CI job runs the render check.** It only runs if a human runs it. A Chromium
base-image bump can legitimately turn a template red — treat a `test:render`
failure after such a bump as a template limits mismatch to reconcile, not
necessarily a regression in the change that triggered the run.

Two operational gotchas from building this feature:

- `mvn -pl <module> test` can print `BUILD SUCCESS` against **stale installed
  jars** while the source has moved on. Run
  `mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external`
  before trusting a per-module test run.
- There is **no Maven wrapper** in this repo — `./mvnw` does not exist. Use
  `mvn` directly.
