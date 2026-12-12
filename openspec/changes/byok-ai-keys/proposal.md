# Proposal

## Why

ExpressAi pays every account's AI bill (Anthropic, OpenAI, Gemini), so its costs grow with every
owner's usage, and paid plans are uncapped. ExpressAi is about to publish its code as open source
(a separate change) while staying a hosted service. Before that, each owner should pay for their own
AI: the platform covers a small trial allowance, and past it the assistant runs on the owner's own
provider keys.

## What Changes

- An owner can add their own **Anthropic**, **OpenAI** and **Gemini** API keys to the account (one
  set per account, shared by all its assistants). Each key is tested when it is saved, stored
  encrypted, and never shown back beyond its last four characters.
- A paid call uses the owner's key for that provider when there is one. Only calls made with
  platform keys count toward the platform allowance.
- **The allowance is the same on every plan**: today's $2/month cap on platform keys applies to
  FREE, BASIC and PRO alike. Subscriptions pay for the hosted service and its features, not AI.
  **BREAKING** for paid accounts, which today are uncapped on platform keys.
- **Anthropic is required** to keep the assistant talking once the allowance is used: with no
  Anthropic key, the existing cap-reached behaviour applies (one notice per customer
  conversation, a plain reply on the owner thread, a refused test chat). The owner-facing wording
  now points to "add your Anthropic key".
- **OpenAI and Gemini are optional.** Once the allowance is used and there is no key:
  - Without OpenAI, voice notes are not transcribed and the voicemail greeting audio cannot be
    regenerated.
  - Without Gemini, Instagram Lab AI image designs are unavailable. Template designs still work.
- **Voice calls** need the owner's OpenAI key **and** a paid plan, because LiveKit minutes and the
  SIP trunk stay on ExpressAi's bill. The call's model runs on the owner's OpenAI key.
- **A failing owner key never falls back to platform keys.** A revoked key, or one with no credit
  left, is marked failing. The owner is emailed and sees a banner, and that provider's features
  behave as if the allowance were spent until the key is fixed.
- **Existing accounts get notice.** Accounts uncapped today keep their current behaviour for 30
  days after deploy. During that time they get an email and a dashboard banner telling them to add
  their AI keys by that date. A negative `users.spend_cap_micros` stays as an operator override:
  "platform pays, uncapped", for accounts ExpressAi chooses to sponsor.
- The 80%/100% cap emails and the dashboard banner explain that the allowance is free, and link to
  the AI keys settings.

## Capabilities

### New Capabilities
- `ai-provider-keys`:
  - The owner's own AI provider keys: adding, testing, replacing and removing them.
  - Which key a paid call uses, and when the platform allowance applies.
  - What happens when a key is missing or failing.
  - Voice calls on the owner's key.
  - The transition of existing accounts.

### Modified Capabilities
- `credential-storage`: AI provider keys join the list of credentials encrypted at rest.
- `assistant-test-chat`: "cap reached" becomes "allowance used and no Anthropic key", and a test
  chat on the owner's key is not capped by the platform.
- `assistant-supervisor`: the 50% rule for proactive model calls applies only to the platform
  allowance. An account on its own Anthropic key keeps its proactive wakes, within the existing
  per-day budget.

## Impact

- **Backend**:
  - A new migration adds an `account_ai_keys` table (encrypted with `SecretCipher`), a
    `paid_by` column on `usage_events`, and a `users.platform_ai_grace_until` column.
  - A new port resolves the key for the current call, from the account of the bot named by
    `SpendAttribution`.
  - All paid gateways move from start-up `x-api-key` / `Authorization` headers to per-request
    keys: `AnthropicAiGateway`, `AnthropicOwnerAdminGateway`, `AnthropicReaderGateway`,
    `AnthropicWebsiteKnowledgeGateway`, `AnthropicInstagramCreativeGateway`,
    `OpenAiTranscriptionGateway`, `OpenAiSpeechSynthesisGateway`, `GeminiImageGenerationGateway`.
  - `SpendBudgetService` / `SpendGuard` (spec `2026-10-06-spend-cap-design.md`) become
    provider-aware.
  - `monthly-caps-usd` gains every plan.
  - New account endpoints under `/api/account/ai-keys`.
  - `InternalVoiceController` `/session` carries the owner's OpenAI key to the voice agent.
- **Voice agent** (`voice/agent.py`): builds its OpenAI models with the key from `/session`
  instead of its own secret, when one is given.
- **Frontend**:
  - An "AI keys" section on the billing page, with a Next API route that only forwards (the web
    app stores no credentials).
  - New wording on `SpendCapBanner` and the cap emails.
  - The voice-calls switch explains it needs a paid plan and an OpenAI key.
- **Docs**: `CLAUDE.md` (account spend monitor and test chat paragraphs), `docs-site` billing
  pages, and an `/admin/spend` column showing who paid.
- **Out of scope**:
  - Publishing the code: license, history audit, repo clean-up, self-hosting guide. That is a
    separate change.
  - Per-assistant keys.
  - Owner-set spending limits on their own key.
  - TypeSafe: it stays on the platform key, priced at zero today.
