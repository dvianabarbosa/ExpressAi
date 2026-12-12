# Design

## Context

The reasons for the change are in proposal.md. Requirements are in `specs/ai-provider-keys/spec.md`.

What exists today:
- **API keys are fixed at start-up.** `AnthropicClientConfig` builds three `RestClient` beans (chat,
  owner admin, Instagram Lab) with `defaultHeader("x-api-key", platformKey)`.
  `OpenAiClientConfig` sets `Authorization: Bearer platformKey` the same way. Gemini keeps its key
  in a field and puts it on each request.
- **Every paid call already knows its bot.** `SpendAttribution` is a thread-local scope that every
  entry point opens (a project rule). `UsageMeter.admit()` is called before each primary paid
  request and throws `SpendCapReachedException` when `SpendGuard.capReached(botId)` is true.
  `usage_events` records one row per call.
- **The cap ignores providers.** `SpendBudgetService` resolves the account cap as
  `users.spend_cap_micros` (negative = uncapped), else `monthly-caps-usd[plan]`. A plan with no
  entry is uncapped, which today means everything except FREE. It sums all of the month's spend,
  whatever the provider.
- **The voice agent** (`voice/agent.py`) uses the LiveKit Cloud secret `OPENAI_API_KEY`, read
  implicitly by the LiveKit OpenAI plugin. It fetches its per-call context from the backend's
  internal `/session` endpoint.

## Goals / Non-Goals

**Goals:**
- One place decides, for each paid call, whether it uses the owner's key or the platform key. No
  gateway contains its own rule.
- The allowance only counts platform-paid spend, and only refuses platform-paid calls.
- An owner key can never leak into logs, responses or the web app's database.

**Non-Goals:**
- Per-assistant keys, owner-set spending limits on their own key, and showing the owner their
  provider spend in currency. The ledger has the data, but the provider's console is the source of
  truth for their bill.
- TypeSafe. The claim check stays on the platform key; its price row is zero.
- Moving the voice platform (LiveKit, SIP) to the owner.

## Decisions

### D1. Storage: an `account_ai_keys` table, one row per (user, provider)

Migration V132:
- `account_ai_keys(user_id, provider, key_cipher, key_last4, status, verified_at, failing_since,
  failing_reason, failing_notified_at, updated_at)`, primary key `(user_id, provider)`.
- `provider` is `ANTHROPIC | OPENAI | GEMINI` (domain enum `AiProvider`).
- `status` is `ACTIVE | FAILING`.
- `key_cipher` goes through `SecretCipher` (`v1:` prefix), as `credential-storage` requires.
- `failing_reason` is a fixed code (`INVALID_KEY`, `NO_CREDIT`, `PERMISSION`), never provider text.

Alternative considered: storing keys as `integrations` rows. Rejected: integrations belong to a bot,
the keys belong to the account, and integrations carry OAuth fields that don't apply here.

### D2. Resolution: an `AiCredentials` port, resolved from `SpendAttribution`

There is a new outbound port `AiCredentials.resolve(AiProvider) -> AiCredential`. An
`AiCredential` is `(String apiKey, PaidBy paidBy)`, with `PaidBy` either `OWNER` or `PLATFORM`.
Resolution order:
1. Find the bot in `SpendAttribution.currentBotId()`. With no bot, return the platform key: the
   call is unattributed, as it is today.
2. Find the bot's account, then that account's key row for the provider:
   - `ACTIVE`: return the owner's key.
   - `FAILING`: throw `AiKeyUnavailableException(provider)`. Never fall back to the platform key.
3. With no row, return the platform key, after the provider-aware guard admits the call (D4).

The bot → account → key lookup is cached for 60 s, keyed by `(userId, provider)`. The cache
holds the cipher text and decrypts on use, so no plaintext key sits in a long-lived map. Saving,
removing or marking a key failing evicts that account's entry, so a new key works on the next
call.

`admit()` folds into `resolve`, so gateways make one call instead of two. `UsageMeter.admit()` is
kept as a thin delegate until every gateway has moved.

Alternative considered: passing the key down through each use case and port signature. Rejected:
that would touch dozens of call sites. `SpendAttribution` already carries exactly this context, and
the project rule that every entry point opens it is what keeps spend attributed.

### D3. Gateways: a per-request header, with no key on the shared clients

- The three Anthropic `RestClient` beans lose `defaultHeader("x-api-key", …)`. Each gateway sets
  `.header("x-api-key", cred.apiKey())` on the request.
- The OpenAI client loses `defaultHeader("Authorization", …)` the same way.
- Gemini already sets its key per request, so it only switches its source to `resolve(GEMINI)`.
- Every `usageMeter.record(...)` gains `paidBy` from the same credential:
  - `UsageRecord` gets a new `paidBy` field, defaulting to `PLATFORM`.
  - `usage_events` gets a `paid_by` column (V132, default `PLATFORM`, so existing rows are
    unaffected).

A provider error on an owner's key is classified once in a shared helper,
`ProviderKeyErrors.classify(provider, status, body)`:
- Anthropic: 401, 403, and 400 with `credit balance` in the body.
- OpenAI: 401, and 429 with `insufficient_quota`.
- Gemini: 400 `API_KEY_INVALID` and 403.

A key failure (as opposed to a 5xx or a timeout) calls `AiCredentials.markFailing(...)` and throws
`AiKeyUnavailableException`. The response body goes through `LogText.bounded`, as today. The key
itself is never put into a log line or exception message.

### D4. The guard becomes provider-aware

- `SpendGuard.capReached(botId)` becomes `platformCapReached(botId)`. It sums only rows with
  `paid_by = PLATFORM`.
- A new `SpendGuard.canSpend(botId, provider)` is true when the provider has an `ACTIVE` owner key,
  or when the platform cap is not reached.
- Existing explicit checks switch from `capReached(botId)` to `canSpend(botId, ANTHROPIC)`:
  - the customer turn on WhatsApp and Instagram, which sends `SpendCapNotice`;
  - the owner agent reply;
  - the test chat (402);
  - Instagram Lab text (402);
  - the supervisor's 50% rule, which uses `usedFraction` only when there is no Anthropic key.
- Two checks use other providers:
  - Instagram Lab AI design checks `canSpend(botId, GEMINI)`.
  - Voice-note transcription checks `canSpend(botId, OPENAI)`. When that fails but Anthropic
    passes, the existing "please type it" fallback runs instead of the cap notice.
- `AiKeyUnavailableException` is handled at the same points as `SpendCapReachedException`. The two
  share a parent exception, `AiSpendRefusedException`, so each handler catches one type.

### D5. The allowance is the same on every plan, with a sponsor override and a grace column

- `monthly-caps-usd` lists `FREE`, `BASIC`, `PRO` and `BUSINESS`, all `${SPEND_CAP_FREE_USD:2}`.
  The "a plan with no entry is uncapped" fallback becomes "uses the FREE value", so a plan added
  later is never uncapped by accident.
- A negative `users.spend_cap_micros` still means "uncapped on platform keys". That is the sponsor
  override, set by hand.
- V132 adds `users.platform_ai_grace_until TIMESTAMPTZ`. While it is in the future,
  `platformCapReached` behaves as it did before this change:
  - plan with an entry: its cap;
  - plan without an entry: uncapped.

  The migration sets `deploy time + 30 days` for every user who is uncapped under the old rule:
  plan not in the old map and `spend_cap_micros IS NULL`. Users with a negative override don't
  need it. FREE users are already capped at $2.

Alternative considered: a feature flag flipped on day 30. Rejected: a per-user date is visible on
the dashboard ("add your key by 10 January"), and it can be extended for one customer by hand.

### D6. Key test before save

`TestAiKeyGateway.test(provider, key)` calls a free endpoint:
- Anthropic `GET /v1/models`, with headers `x-api-key` and `anthropic-version`;
- OpenAI `GET /v1/models`;
- Gemini `GET /v1beta/models?key=` (the key goes in a header, `x-goog-api-key`, so it stays out of
  URL logs).

The result is one of:
- `OK`: the key is saved `ACTIVE` and any failing mark is cleared;
- `REJECTED(reason)`: 400, nothing saved;
- `UNREACHABLE`: 503, nothing saved.

The test has its own 10 s timeout. It is not metered: it costs nothing, and the key isn't saved
yet.

### D7. API and dashboard

Backend endpoints (owner session, account scope):
- `GET /api/account/ai-keys` returns each provider's
  `{provider, status: NONE|ACTIVE|FAILING, last4, failingReason, verifiedAt}`.
- `PUT /api/account/ai-keys/{provider}` takes `{apiKey}`, tests the key, then saves it.
- `DELETE /api/account/ai-keys/{provider}`.

`GET /api/account/billing` `spend` gains:
- `platformSpent`, which replaces `spent` (kept as an alias for a release);
- `ownKeys`, a list of the providers with an `ACTIVE` key;
- `graceUntil`.

Frontend:
- An "AI keys" card on `/dashboard/billing`, with one row per provider: status pill, last four
  characters, Replace, Remove. A short line under each says what the key unlocks:
  - Anthropic: "required after the free allowance";
  - OpenAI: "voice notes and calls";
  - Gemini: "AI image designs".
- The Next route `app/api/account/ai-keys` forwards to the backend and stores nothing, like every
  other credential route.
- `SpendCapBanner` gains three states:
  - grace ("add your AI key by <date>");
  - allowance-used-no-key;
  - key failing.

  It shows nothing when the Anthropic key is `ACTIVE`.
- The voice-calls switch reads `plan != FREE && ownKeys has OPENAI || sponsored` and says what is
  missing.

### D8. Voice calls on the owner's key

- `/session` refuses the call, so the agent says its fallback line, when the account is on FREE and
  not sponsored, or when OpenAI is unavailable for it.
- Otherwise `/session` adds `openaiApiKey` to its response (internal endpoint, already
  authenticated by the agent's shared secret) and `paidBy`.
- `voice/agent.py` builds its OpenAI realtime/live model and its TTS with
  `api_key=session.openaiApiKey` when present, and falls back to its environment key only for
  sponsored or grace-period accounts. In practice the backend sends the platform key in that case
  too, so the agent always uses the key it is given.
- Voice-minute spend is recorded at report time with the `paidBy` from `/session`.
- The agent never logs the session payload; today it logs names and ids only, and that stays.

Alternative considered: the agent fetching the key itself. Rejected: it would need a second
credential and endpoint, while `/session` is already the per-call handshake.

### D9. Telling the owner

- `SpendBudgetService`'s cap emails gain the AI keys link, and drop "Need more? Reply and we'll find
  the right plan", since plans no longer buy AI.
- New one-off emails, with claims in `spend_alerts`:
  - `GRACE_START` and `GRACE_7D`;
  - `KEY_FAILING`, once per failing period per provider, claimed through
    `account_ai_keys.failing_notified_at`.
- All of these go through platform mail, in es/en as today.

## Risks / Trade-offs

- [A paid account's assistant goes quiet on day 31 because the owner ignored two emails and a
  banner.] → The customer still gets the notice, and the owner gets the 100% email. The operator
  can extend `platform_ai_grace_until` or set the sponsor override by hand for one account.
- [A cached owner key outlives its removal.] → Save, remove and mark-failing
  evict the cache in the same request, and the TTL is 60 s at most.
- [A call is classified as a key failure when it was a transient provider error, so a good key is
  marked failing.] → Only the listed status/body pairs count. 5xx, timeouts and 429 rate limits
  never mark a key. Saving the same key again clears the mark after a passing test.
- [The owner's Anthropic account has lower rate limits than the platform's, so bursts get 429s.]
  → A 429 that isn't about quota is treated like today's transient failure. The burst worker
  already retries and replies honestly on failure.
- [Prompt caching stops spanning accounts once their keys differ.] → The cached prefix is already
  per bot, so nothing is lost.
- [Unattributed calls stay on the platform key, unlimited.] → This is unchanged from today, and
  the admin page shows them as "unattributed". Fixing a missed scope is a bug, not part of this
  change.
- [The voice agent receives an owner key over the internal `/session`.] → It's the same trust
  boundary as today's per-call context: internal network, shared-secret auth, never logged.

## Migration Plan

1. Deploy backend V132, then the frontend, per the operator's home-server runbook (private). Grace dates start at
   the moment the migration runs.
2. Check with the SQL owed to Danilo:
   - `SELECT count(*) FROM users WHERE platform_ai_grace_until IS NOT NULL` matches the
     paid-and-uncapped count taken before the deploy;
   - The sponsored accounts' `spend_cap_micros` are still negative.
3. Deploy the voice agent (`lk agent deploy`) after the backend, because older agents ignore the
   new `/session` fields and keep using their environment key, which is safe.
4. Walk through on prod with a test account:
   - add an invalid key (rejected), then a real Anthropic key;
   - check that the ledger row says `OWNER`;
   - revoke the key at Anthropic and check the failing email and banner.
5. Rollback: re-deploy the previous image.
   - V132 only adds columns and a table, so the previous release ignores them and runs everyone on
     platform keys again, with paid plans uncapped.
   - Owner keys stay encrypted in the table, unused.

## Open Questions

- Exact wording of the grace and failing emails (es/en) and the billing-page copy. They can be
  settled during implementation without changing the behaviour.
- Whether to show owners an estimate of their own-key spend from the ledger. Deferred: it's
  display-only, and the data is already recorded.
