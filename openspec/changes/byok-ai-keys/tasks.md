# Tasks

## 1. Domain and storage

- [x] 1.1 Add the `AiProvider` enum (ANTHROPIC, OPENAI, GEMINI), the `PaidBy` enum (OWNER, PLATFORM) and the `AiKeyStatus` enum (ACTIVE, FAILING) to core-domain. Each gets a `*Test` that pins its list; verify they pass.
- [x] 1.2 Write migration V132:
  - the `account_ai_keys` table (design D1);
  - the `usage_events.paid_by` column, default `PLATFORM`;
  - the `users.platform_ai_grace_until` column, set to `now() + 30 days` for users uncapped under the old rule (plan has no entry in `monthly-caps-usd`, and `spend_cap_micros IS NULL`).

  Verify with a Testcontainers IT: a FREE user, a PRO user and a PRO user with a negative override get, in that order, no grace, a grace date, and no grace.
- [x] 1.3 Add the `AccountAiKeyRepository` port and JPA adapter. The key is stored through `SecretCipher`, with only the last four characters in plain text. Verify with an IT that reads the raw row: it starts with `v1:` and holds no plaintext key.

## 2. Key resolution and the provider-aware guard

- [x] 2.1 Implement `AiCredentials.resolve(provider)` (design D2):
  - no attributed bot: the platform key;
  - ACTIVE: the owner's key;
  - FAILING: `AiKeyUnavailableException`;
  - no key: the platform key after the guard admits the call.

  Add the 60 s cache, evicted on save, remove and mark-failing. Verify with unit tests covering each branch and eviction.
- [x] 2.2 Add `paidBy` to `UsageRecord` and `usage_events`. Verify that `MeterUsageService` stores it, defaulting to PLATFORM.
- [x] 2.3 Make the spend guard provider-aware (design D4 and D5):
  - `platformCapReached` sums only `paid_by = PLATFORM`;
  - `canSpend(botId, provider)`;
  - every plan gets the allowance, with unknown plans using the FREE value;
  - the negative override means uncapped;
  - a grace date in the future applies the old rule.

  Add the shared parent exception `AiSpendRefusedException`. Verify with `SpendBudgetServiceTest` cases for: FREE, PRO after grace, PRO in grace, sponsored, own Anthropic key over the allowance, and own-key spend not counted.

## 3. Gateways on per-request keys

- [x] 3.1 Add `ProviderKeyErrors.classify` for Anthropic, OpenAI and Gemini (design D3). Verify with unit tests:
  - each listed status/body pair counts as a key failure;
  - 5xx, timeouts and rate-limit 429s don't.
- [x] 3.2 Move the Anthropic gateways to a per-request `x-api-key` from `AiCredentials`, recording `paidBy` and marking a key failing on a key failure: `AnthropicAiGateway`, `AnthropicOwnerAdminGateway`, `AnthropicReaderGateway`, `AnthropicWebsiteKnowledgeGateway` and `AnthropicInstagramCreativeGateway`. Remove `defaultHeader("x-api-key")` from `AnthropicClientConfig`. Verify:
  - the gateway tests (MockRestServiceServer) assert the owner's key is sent for an owner-attributed bot, and the platform key for an unattributed call;
  - a 401 on an owner key never retries with the platform key.
- [x] 3.3 Move `OpenAiTranscriptionGateway` and `OpenAiSpeechSynthesisGateway` to a per-request `Authorization`, and remove the default header from `OpenAiClientConfig`. Move `GeminiImageGenerationGateway` to `resolve(GEMINI)`, with the key sent as the `x-goog-api-key` header. Verify with the same gateway-test assertions as 3.2.
- [x] 3.4 Check that no log line or exception message carries a key. Grep the changed gateways for key concatenation, and add a test that triggers a key failure and asserts the captured log has no key. Verify both are clean.

## 4. Refusal points

- [x] 4.1 Switch the explicit checks to `canSpend(botId, ANTHROPIC)` and catch `AiSpendRefusedException`, in each of:
  - the WhatsApp and Instagram customer turn (`SpendCapNotice`);
  - the owner agent reply, whose new wording points to the AI keys settings;
  - the test chat (402, new message);
  - Instagram Lab text generation (402).

  Verify the existing cap tests pass with the new names, plus one new test each for "own key over the allowance answers".
- [x] 4.2 Two checks use other providers. Voice-note transcription checks OPENAI: when OpenAI is refused but Anthropic is allowed, the "please type it" fallback runs instead of the notice. Instagram Lab AI design checks GEMINI, and template designs still run. Verify with service tests for both scenarios in `specs/ai-provider-keys`.
- [x] 4.3 Apply the supervisor's 50% rule only to accounts with no ACTIVE Anthropic key. Verify the existing supervisor spend tests pass, and that a new test with an own key runs the wake.

## 5. Owner API and notifications

- [x] 5.1 Add `TestAiKeyGateway` (design D6: free model-list calls, 10 s timeout, OK / REJECTED / UNREACHABLE). Verify with MockRestServiceServer tests per provider.
- [x] 5.2 Add `GET/PUT/DELETE /api/account/ai-keys` (design D7). PUT tests the key before saving and keeps the old key when the test fails. Responses carry no key. Verify with `BotController`-style web tests: 400 on rejected, 503 on unreachable, and no `apiKey` in any response body.
- [x] 5.3 Extend `GET /api/account/billing` `spend` with `platformSpent`, `ownKeys` and `graceUntil`, keeping `spent` as an alias. Verify with the billing controller test.
- [x] 5.4 Update the cap emails (AI keys link, no "find the right plan" line) and add the `GRACE_START`, `GRACE_7D` and `KEY_FAILING` emails, es/en, each claimed once. Verify with `SpendBudgetService` / alerts tests that each email is sent once per period.

## 6. Voice calls

- [x] 6.1 `/session`:
  - refuses FREE accounts that aren't sponsored, and accounts with OpenAI unavailable;
  - otherwise returns `openaiApiKey` and `paidBy`;
  - voice spend at report time records `paidBy`.

  Verify with `InternalVoiceController` tests for all three cases.
- [x] 6.2 `voice/agent.py` builds its OpenAI live/realtime model and TTS with the session's `openaiApiKey` when present, and never logs it. Verify with `test_agent.py` / `test_context.py` cases: the key is passed, and it is absent from the captured log output.
- [x] 6.3 The voice-calls switch in the dashboard explains the missing paid plan or OpenAI key. Verify `tsc` and `eslint` are clean, and look at the switch in a FREE and in a paid-without-key state.

## 7. Dashboard

- [x] 7.1 Add the Next route `app/api/account/ai-keys` (forward only, no storage) and the "AI keys" card on `/dashboard/billing`: status pill, last four characters, Replace, Remove, and what each key unlocks. Follow DESIGN.md: 44 px tap areas, zinc colours, no accent misuse. Verify `tsc` and `eslint` are clean, then save, reject and remove a key against a local backend.
  - Verified 2026-12-11 in headless Chrome against the local backend: the card loads, a rejected key shows the provider's refusal, a saved key shows "Activa · termina en CRD3", and removing it shows "Sin clave". The list's `GET` route (`app/api/account/ai-keys/route.ts`) was missing at first and was added.
- [x] 7.2 Add the `SpendCapBanner` states: grace date, allowance used with no Anthropic key, key failing, and hidden with an ACTIVE Anthropic key. Add the translations (es, en, pt-BR, va as the file carries). Verify by rendering each state locally.

## 8. Documentation and integration

- [x] 8.1 Update `CLAUDE.md`:
  - the account spend monitor paragraph: allowance on every plan, `paid_by`, owner keys win, no fallback;
  - the test chat paragraph;
  - a new "a new paid gateway call must take its key from `AiCredentials`" rule.

  Update the docs-site billing page (es/en/pt-BR via `translate.mjs`). Verify `npm run build` passes in `docs-site/`.
- [x] 8.2 Run the full backend tests on fresh jars, `mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external`, then `mvn test`. Also run frontend `tsc`, `eslint` and `npm run build`. Verify they all pass.
- [x] 8.3 Local end-to-end test with the Anthropic stub:
  - FREE account over the allowance gets the notice;
  - after adding a key it answers, and the ledger row says `OWNER`;
  - a stubbed 401 marks the key failing and sends one email.

  Verify by recording the observed rows and emails in the PR.
  - Verified 2026-12-11 with a local stub for Anthropic and Mailpit; the test chat was the observable (WhatsApp webhooks were not simulated). Results are recorded in the PR.

## Workflow follow-up

- Deploy the backend (V132), then the frontend, then `lk agent deploy`, per the operator's home-server runbook (private) and design "Migration Plan".
- Hand Danilo the grace and sponsor check SQL. Walk through on prod with a test account.
- Archive the change after the prod walk-through.
- Then propose the separate open-source release change: history audit with gitleaks, repo clean-up, AGPL license, self-hosting README.
