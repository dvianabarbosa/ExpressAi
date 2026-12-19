# Design

## Context

See proposal.md for why. Requirements are in `specs/ai-allowance/spec.md` and the three deltas.

What exists today, from `byok-ai-keys` (complete, not archived):
- `AiCredentialsService.resolve(provider)` is the one door every paid gateway uses. It returns
  the owner's key from `account_ai_keys` when one is `ACTIVE`, throws
  `AiKeyUnavailableException` when it is `FAILING`, and otherwise admits the call against the
  allowance and returns the platform key. A blank platform key throws `SpendCapReachedException`.
- `SpendBudgetService` (the `SpendGuard`) resolves the allowance as `users.spend_cap_micros`
  (negative = sponsored), else `monthly-caps-usd[plan]` with FREE as the fallback. While
  `users.platform_ai_grace_until` is in the future, only FREE is capped. Every plan's setting is
  `${SPEND_CAP_FREE_USD:2}`, so a self-hosted instance caps every account at $2 a month on the
  operator's own keys. `canSpend`, `usedFraction`, `voicePlanAllowed` and
  `platformVoiceAllowed` all have own-key or grace branches.
- `PlanResolver` already knows whether billing is configured (billing Stripe API key set), and uses
  it to choose the default plan (`self-host-plan-limits`).
- The eight paid gateways call `ProviderKeyErrors.classify` on 401/403/quota errors and
  `AiCredentials.markFailing`. `usage_events.paid_by` and `voice_calls.paid_by` record who paid.
- `/session` returns `openaiApiKey` and `paidBy`; `voice/agent.py` builds its OpenAI models with
  that key when present, else with its environment key.
- `InstanceFeaturesController` already reports `platformAi.{anthropic,openai,gemini}` booleans.

## Goals / Non-Goals

**Goals:**
- No code path reads, stores or forwards an owner-supplied AI key.
- `AiCredentials` stays the single door, so gateways keep one call and no gateway grows its own rule.
- The allowance follows billing the same way the default plan does: capped on a selling instance,
  uncapped on a self-hosted one unless the operator says otherwise.

**Non-Goals:**
- Dropping `paid_by` columns or the `PaidBy` type. History keeps its `OWNER` rows; the columns cost
  nothing.
- Changing the per-minute voice price, the 60 s guard cache, or the cap emails' 80 % / 100 %
  thresholds.
- Overage billing.

## Decisions

### D1. `AiCredentials` keeps its shape and loses the owner branch

`resolve(provider)` becomes: admit against the allowance when a bot is attributed, then return the
platform key with `PaidBy.PLATFORM`. A blank platform key still throws `SpendCapReachedException`
before any request. `resolveContinuing` skips the admission, as today. `markFailing` is removed.

`AiCredential` keeps its `paidBy` field (always `PLATFORM` now), so the eight gateways only lose
their `ProviderKeyErrors` calls and keep their `record(..., cred.paidBy())` lines. Collapsing the
field is left for a later cleanup.

Alternative considered: deleting `AiCredentials` and going back to start-up headers. Rejected:
per-request keys are already in place everywhere, and the single door is where admission lives.

### D2. Refusal types: one parent, one child

`AiKeyUnavailableException` is deleted. `AiSpendRefusedException` stays as the parent of
`SpendCapReachedException`, so the handlers in `IngestIncomingWhatsappMessageService`,
`IngestIncomingInstagramMessageService`, `OwnerAgentService`, `TestChatService`,
`InstagramGenerationWorker` and `RestExceptionHandler` keep catching one type and only lose their
key-specific wording. `RestExceptionHandler` drops `ai_key_rejected` / `ai_key_unreachable`.

### D3. Allowance resolution follows billing

The per-plan settings become blank by default:

```
monthly-caps-usd:
  FREE:     ${SPEND_CAP_FREE_USD:}
  BASIC:    ${SPEND_CAP_BASIC_USD:}
  PRO:      ${SPEND_CAP_PRO_USD:}
  BUSINESS: ${SPEND_CAP_BUSINESS_USD:}
```

"Plan" here is the account's **effective plan** (`PlanResolver.effectivePlan`: the subscription,
else the instance default), never `users.plan`, which is the Instagram Lab tier and is not what
Stripe sets. A plan that cannot be read leaves the account uncapped for that read (fail open).
The voice plan check uses the same effective plan.

An account's allowance resolves in this order:
1. `users.spend_cap_micros`: negative means uncapped, otherwise that amount.
2. The plan's setting, when the operator set it.
3. Billing configured: the built-in hosted default for the plan (FREE $2, BASIC $5, PRO $15,
   BUSINESS $40), or the FREE default for a plan not listed.
4. Billing not configured: uncapped.

The "billing configured" test is the one `PlanResolver` already uses, exposed so `SpendConfig`
can read it, rather than repeated. The startup log line that prints the default plan also prints
the effective allowances, so an operator sees "AI allowance: uncapped (no billing)" once.

The built-in defaults are about 15–20 % of each plan's list price. They are a proposal (see Open
Questions) and live in one constant map next to `LEGACY_CAPPED_PLAN`'s replacement.

Alternatives considered:
- One `SPEND_CAPS_ENABLED` switch. Rejected: an operator setting `SPEND_CAP_BUSINESS_USD=20` would
  also have to remember the switch.
- Keeping `${SPEND_CAP_FREE_USD:2}` defaults in YAML. Rejected: YAML can't tell "the operator set
  it" from "the default", so a self-hosted instance would stay capped.

### D4. `SpendGuard` without own keys or grace

- `canSpend(botId, provider)` → `!platformCapReached(botId)` (the interface default; the override
  is removed).
- `usedFraction` → the ledger fraction, 0 when uncapped.
- `voicePlanAllowed` → sponsored or effective plan is not FREE (the grace and legacy-capped terms
  go).
- `platformVoiceAllowed` is removed. The voice gate becomes `voicePlanAllowed && !platformCapReached`,
  plus a configured instance OpenAI key.
- `notifyOwners` loses `hasActiveAnthropicKey` and `notifyGrace`. `GRACE_START`, `GRACE_7D` and
  `KEY_FAILING` stop being written; existing `spend_alerts` rows of those kinds are left alone.
- Cap emails link to `${expressai.app.base-url}/dashboard/billing` (the `#ai-keys` anchor goes)
  and say "upgrade your plan" when checkout is offered, or "the allowance resets on <date>" when it
  is not.

### D5. Migration V2: notices first, then drop

```
CREATE TABLE ai_key_removal_notices (
  user_id     TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  providers   VARCHAR(64) NOT NULL,      -- e.g. 'ANTHROPIC,OPENAI'
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  notified_at TIMESTAMPTZ
);
INSERT INTO ai_key_removal_notices (user_id, providers)
  SELECT user_id, string_agg(provider, ',' ORDER BY provider) FROM account_ai_keys GROUP BY user_id;
DROP TABLE account_ai_keys;
ALTER TABLE users DROP COLUMN platform_ai_grace_until;
```

The notice table holds no secret, only who had a key with which providers. A small
`AiKeyRemovalNotices` service runs on the existing hourly owner-notification tick. For each
unnotified row it claims it (`UPDATE … SET notified_at = now() WHERE user_id = ? AND notified_at IS
NULL`), then sends one platform email in the account's language (es/en), naming the providers and
linking to each provider's key console. A failed send keeps the claim, like the cap emails: one
lost email is better than repeated ones. On an instance without platform mail the rows stay
unnotified, and one WARN line is logged at startup with the count. A later change drops the table.

Alternative considered: emailing from a startup runner before the migration drops the table.
Rejected: Flyway runs before the application context, and an email inside a migration can't be
retried.

### D6. Voice: no key on the wire

- `BuildVoiceSessionContextService` stops resolving a credential for the agent. Its gate is D4's
  voice gate, and a refusal stays a `SpendCapReachedException`, so the agent says its fallback line.
- `/session` drops `openaiApiKey` and `paidBy` from its response. `RecordVoiceCallService` records
  every call as `PLATFORM`, whatever the agent sends.
- `voice/context.py` stops reading `openaiApiKey`. `voice/agent.py` drops the `openai_api_key`
  parameters and `_api_key_kwargs`, so its models use `OPENAI_API_KEY` from the agent's environment
  as they did before `byok-ai-keys`. Tests in `voice/test_*.py` follow.
- Order: deploy the backend first. An agent still on the old code finds no key in `/session` and
  falls back to its environment key, which is already its behaviour for platform-paid calls.

### D7. Dashboard and web app

- Delete `AiKeysCard.tsx`, `app/api/account/ai-keys/route.ts` and
  `app/api/account/ai-keys/[provider]/route.ts`, and remove the card from the billing page.
- `SpendCapBanner`: two states remain, "80 % used" and "allowance used". Both link to the billing
  page. No banner for an uncapped account.
- `TestChatPanel`: the 402 message says the monthly AI allowance is used and links to the billing
  page. With `platformAi.anthropic` false, the panel says AI is not configured on this instance
  instead.
- `VoiceCallsPanel`: allowed when the plan is not FREE (or sponsored) and the instance has voice and
  `platformAi.openai`. The "add your OpenAI key" text goes.
- `GET /api/account/billing` `spend`: `ownKeys` and `graceUntil` are removed; the spend amounts stay.
- The admin spend page keeps its owner-paid column for past months, and hides it when the period
  has no owner-paid spend.
- Landing (`HomeClient.tsx`): the "Bring your own AI keys" tile becomes a self-hosting message
  ("Self-host it with your own AI keys"), since only an operator brings keys now.
- Translations: remove the AI keys strings and add the new banner and test chat strings in every
  locale.

### D8. Superseding `byok-ai-keys`

`byok-ai-keys` is archived with `--skip-specs`, so `ai-provider-keys` never reaches the main
specs and its deltas to `credential-storage`, `assistant-test-chat` and `assistant-supervisor` are
not applied. The main `assistant-supervisor` spec already describes the end state (no own-key
exemption from the 50 % rule; uncapped accounts have none), so this change has no delta for it.

## Risks / Trade-offs

- [Paid accounts that were uncapped during the grace period hit their plan's allowance right at
  deploy.] → The per-plan defaults are higher than the old flat $2. The operator can set a
  negative or larger `spend_cap_micros` for any account before the deploy. The 80 % / 100 %
  emails and banner still go out.
- [An owner keeps using a key we deleted, without revoking it.] → The key was never exposed
  beyond the database. The email recommends revoking it, and the notice table records that the
  email went out.
- [A self-hosted instance silently becomes uncapped after upgrading.] → That is the intended
  default, the same as the default plan's. The startup log states it, and `configuration.md`
  documents the four variables.
- [The operator's own key fails, for example a revoked key or no credit.] → Every account's AI
  stops, as it would have before `byok-ai-keys`. The existing transient-failure handling replies
  honestly, the `[spend]` and gateway WARN lines show it, and the operator spend alerts are
  unchanged. Nothing marks any key failing any more.
- [Voice cost is bounded only by the dollar allowance.] → Voice minutes are priced into the
  allowance at report time, so one long call can overshoot by at most that call. Calls already
  need a non-FREE plan.

## Migration Plan

1. Before deploy, the operator reviews accounts currently in the grace period and sets
   `spend_cap_micros` for any that should stay uncapped or get a larger amount.
2. Deploy the backend (V2 runs: notices created, keys and grace column dropped), then the web app.
   On the hosted service, set the four `SPEND_CAP_*_USD` variables only if the built-in defaults
   should change.
3. Check: `SELECT count(*) FROM ai_key_removal_notices` matches the number of accounts that had
   keys; after the next hourly tick every row has `notified_at` set.
4. Deploy the voice agent (`lk agent deploy`) after confirming its LiveKit Cloud secret
   `OPENAI_API_KEY` is set.
5. Rollback: the previous image expects `account_ai_keys` and `users.platform_ai_grace_until`,
   which V2 dropped. Rolling back needs a forward migration that re-creates the empty table and
   the nullable column (every account then runs on platform keys, as with no keys stored). Deleted
   keys are not restored, by design. Take the usual pre-deploy `pg_dump` anyway.

## Open Questions

- The built-in hosted allowances (FREE $2, BASIC $5, PRO $15, BUSINESS $40) are a proposal. They
  are configuration, so the final numbers can be set at deploy without changing the specs or tasks.
- Exact wording of the removal email and the new banner and test chat strings (es/en/pt-br).
