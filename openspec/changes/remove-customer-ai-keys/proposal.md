# Proposal

## Why

The `byok-ai-keys` change lets owners store their own Anthropic, OpenAI and Gemini keys in the
hosted service. Those keys are bearer credentials with money behind them: they never expire, can
only be revoked by the owner, and a leak would let anyone run up AI bills on every customer's card.
The hosted service runs on a single box where the encryption key sits next to the database, and the
voice path even sends a decrypted key to a third-party runtime (LiveKit Cloud). The hosted service
should not hold customer AI keys at all. A self-hoster is the operator of their own instance and
already puts their own keys in `backend.env`, so the dashboard key store serves nobody there either.

## What Changes

- **BREAKING** The dashboard's AI keys feature is removed everywhere: the "AI keys" card, the
  `/api/account/ai-keys` endpoints, the key test, the failing-key state and emails, and the
  owner-key branch in credential resolution. Every paid AI call uses the instance's own keys from
  configuration. On a self-hosted instance those are the operator's keys.
- Keys already stored are **deleted** by a migration. Each owner who had one gets a single email
  saying the key was removed and that they should revoke it in the provider's console.
- The monthly AI allowance becomes **per plan**: FREE, BASIC, PRO and BUSINESS each have their own
  configurable amount. When an account has used its plan's allowance, AI stops (**hard stop**),
  with the existing cap behaviour: one notice per customer conversation, a plain reply on the owner
  thread, a refused test chat, and the 80 % / 100 % emails. The emails and banner now point to the
  billing page's plans, not to AI keys.
- On an instance **without billing** (no billing Stripe key), accounts have **no AI allowance** by
  default, the same way they get the unlimited plan by default. An operator can still set a cap.
- **Voice calls** go back to the instance's OpenAI key. Voice minutes keep counting toward the
  same allowance, and calls still need a plan other than FREE. `/session` no longer carries an API
  key to the voice agent.
- The 30-day grace period from `byok-ai-keys` (`users.platform_ai_grace_until`, its emails and
  banner) is removed. Paid accounts move to their plan's allowance at deploy.
- The sponsor override (negative `users.spend_cap_micros` = uncapped) stays.
- Docs and copy: CLAUDE.md, the docs site, the self-hosting docs and the landing page stop
  offering "bring your own AI keys" on the hosted service. Self-hosting docs say the operator's
  keys go in `backend.env`.
- `byok-ai-keys` is superseded. Its delta specs are never synced to the main specs.

## Capabilities

### New Capabilities
- `ai-allowance`: the monthly AI allowance each account gets on the instance's keys. Covers how the
  amount is decided (plan, billing, operator override), what counts toward it, the hard stop, what
  the owner and their customers are told, and the guarantee that every call uses the instance's keys.

### Modified Capabilities
- `credential-storage`: adds the requirement that the service stores no AI provider keys for
  owners.
- `assistant-test-chat`: "Metered and capped like customer chat" now refers to the plan's
  allowance and points the owner to the billing page.
- `instance-configuration`: the "No platform AI keys" scenario stops pointing owners to AI keys
  settings that no longer exist.

## Impact

- **Backend**:
  - Removed: `AccountAiKeysController`, `ManageAiKeysService`, `OwnerAiKeys`,
    `AccountAiKeyRepository` and its adapter/entities, `HttpTestAiKeyGateway`,
    `ProviderKeyErrors`, `AiKeyUnavailableException`.
  - Simplified: `AiCredentialsService`, `SpendGuard` / `SpendBudgetService` (no own-key or grace
    branches, per-plan caps, uncapped default without billing), `GetAccountBillingService`,
    `BuildVoiceSessionContextService`, `InternalVoiceController`, the eight paid gateways
    (key-failure classification removed), `RestExceptionHandler`, `InstanceFeaturesController`.
  - Migration V2: notice rows for owners who had keys, drop `account_ai_keys`, drop
    `users.platform_ai_grace_until`. `usage_events.paid_by` and `voice_calls.paid_by` stay for
    history; new rows are always `PLATFORM`.
  - `application.yml`: per-plan `monthly-caps-usd` values, each with its own env variable.
- **Voice agent** (`voice/agent.py`, `voice/context.py`): stops reading `openaiApiKey` from
  `/session` and uses its own environment key.
- **Frontend**: remove `AiKeysCard` and the `app/api/account/ai-keys` routes. Update
  `SpendCapBanner`, `TestChatPanel`, `VoiceCallsPanel`, the billing page, the admin spend page,
  translations and the landing (`HomeClient.tsx`).
- **Docs**: `CLAUDE.md` (account spend monitor, owner AI keys, test chat paragraphs),
  `docs-site` billing, voice and troubleshooting pages (en/es/pt-br), `docs/self-hosting/`
  (`quickstart.md`, `operating.md`, `voice.md`, `configuration.md`).
- **Out of scope**:
  - The WhatsApp Connect relay for self-hosted instances (a separate change).
  - Overage billing past the allowance.
  - The final allowance amounts. They are configuration, and the defaults in design.md are a
    proposal for the operator to confirm.
