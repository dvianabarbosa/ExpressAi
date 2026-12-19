# Tasks

## 1. Allowance follows the plan and billing (D3, D4)

- [x] 1.1 Expose the "billing configured" test from `PlanResolver` (one source, no duplicated Stripe-key check) and verify `PlanResolverTest` covers both answers
- [x] 1.2 Change `application.yml` `monthly-caps-usd` to blank `SPEND_CAP_{FREE,BASIC,PRO,BUSINESS}_USD` settings, and make `SpendConfig` / `SpendProperties` distinguish "set" from "blank"; verify the context-load test still passes
- [x] 1.3 Rewrite `SpendBudgetService.capOf` to the D3 order (override → operator setting → hosted default when billing → uncapped) and remove the grace branch and `LEGACY_CAPPED_PLAN`; verify new `SpendBudgetServiceTest` cases: PRO hosted default, plan without setting gets FREE, no billing = uncapped, no billing + operator BUSINESS $20, negative override, positive override
- [x] 1.4 Remove the own-key and grace terms from `canSpend`, `usedFraction`, `voicePlanAllowed`, and delete `platformVoiceAllowed`; verify `SpendGuard` tests for the supervisor 50 % rule and the voice plan rule pass
- [x] 1.5 Remove `notifyGrace` and `hasActiveAnthropicKey` from `notifyOwners`, and point the 80 % / 100 % emails at the billing page with upgrade-or-reset wording (es/en); verify the email tests assert the new link and that no `GRACE_*` claim is written
- [x] 1.6 Log the effective allowances once at startup next to the default-plan line; verify with a test on the log message for the no-billing case ("uncapped")
- [x] 1.7 Document the four `SPEND_CAP_*_USD` variables and the no-billing default in `docs/self-hosting/configuration.md` (and `.env.example` if it lists spend settings); verify the table matches `application.yml`

## 2. Credential resolution without owner keys (D1, D2)

- [x] 2.1 Reduce `AiCredentialsService` to admit-then-platform-key, remove `markFailing` from `AiCredentials`, and rewire `SpendConfig`; verify `AiCredentialsServiceTest` (attributed call admitted, unattributed call not, blank platform key refused, `resolveContinuing` skips admission)
- [x] 2.2 Remove `ProviderKeyErrors` and its calls from the eight paid gateways, keeping `LogText.bounded` on provider error bodies; verify each gateway's tests pass and none references `markFailing`
- [x] 2.3 Delete `AiKeyUnavailableException`, keep `AiSpendRefusedException` as the parent of `SpendCapReachedException`, and drop the key-specific wording in the WhatsApp, Instagram, owner agent, test chat and Instagram Lab handlers; verify their cap-reached tests pass with the allowance wording
- [x] 2.4 Drop `ai_key_rejected` / `ai_key_unreachable` from `RestExceptionHandler` and keep the 402 `spend_cap_reached` body; verify `RestExceptionHandlerTest`

## 3. Remove the owner key store and migrate (D5)

- [x] 3.1 Delete `AccountAiKeysController`, `ManageAiKeysService`, `OwnerAiKeys`, `HttpTestAiKeyGateway`, `AccountAiKeyRepository` and the `persistence/aikeys` adapter, entity and id, plus their tests; verify `mvn -q -DskipTests install` and a request to `/api/account/ai-keys` returning 404 in a web test
- [x] 3.2 Write `V2__remove_customer_ai_keys.sql` per D5 (create `ai_key_removal_notices`, copy one row per user with the provider list, drop `account_ai_keys`, drop `users.platform_ai_grace_until`); verify on a Testcontainers/Postgres migration test that seeds two keys for one user and one for another, and checks two notice rows and no `account_ai_keys` table
- [x] 3.3 Remove `graceUntil` from `SpendBudget`, `JdbcSpendBudgetRepository` and `GetAccountBillingService`, and remove `ownKeys` / `graceUntil` from the billing response; verify `GetAccountBillingServiceTest` and the controller JSON test
- [x] 3.4 Add the `AiKeyRemovalNotices` port, JDBC adapter and service on the hourly owner-notification tick: claim-then-send one es/en platform email naming the providers and their key consoles, keep the claim on failure, and log one startup WARN with the count when platform mail is off; verify unit tests for claim-once, failure-keeps-claim and the no-mail WARN
- [x] 3.5 Update the `credential-storage` paragraph of `CLAUDE.md` to drop AI provider keys from the encrypted list, and the "Credential storage" note in `docs/self-hosting/quickstart.md` and `operating.md` that names owners' AI keys; verify a grep for "AI keys" in those files shows only operator keys

## 4. Voice on the instance key (D6)

- [x] 4.1 Make `BuildVoiceSessionContextService` gate on `voicePlanAllowed && !platformCapReached` plus a configured OpenAI key, with no credential in the session; verify tests for the FREE refusal, allowance-used refusal and allowed paid call
- [x] 4.2 Remove `openaiApiKey` and `paidBy` from the `/session` response in `InternalVoiceController` and `BuildVoiceSessionContextUseCase`, and record every call as `PLATFORM` in `RecordVoiceCallService`; verify the controller test asserts neither field is present and the record test stores `PLATFORM` when the agent sends `OWNER`
- [x] 4.3 Remove `openai_api_key` / `_api_key_kwargs` / `openaiApiKey` from `voice/agent.py` and `voice/context.py`; verify `voice/test_agent.py` and `voice/test_context.py` pass and the agent builds its models with no explicit `api_key`
- [x] 4.4 Update `docs/self-hosting/voice.md` and the docs-site voice pages (`voice-calls/setup.md`, `voicemail.md` in en/es/pt-br) to say calls need a paid plan and run on the instance's OpenAI key; verify none mentions an owner OpenAI key

## 5. Dashboard and web app (D7)

- [x] 5.1 Delete `AiKeysCard.tsx` and the `app/api/account/ai-keys` routes, and remove the card from `app/dashboard/billing/page.tsx`; verify `npm run build` and `npm run lint` pass
- [x] 5.2 Reduce `SpendCapBanner` to the 80 % and allowance-used states linking to the billing page, hidden for uncapped accounts; verify its component test (or add one) for the three cases
- [x] 5.3 Update `TestChatPanel` for the 402 allowance message with a billing link, and for "AI is not configured on this instance" when `platformAi.anthropic` is false; verify the panel test for both
- [x] 5.4 Update `VoiceCallsPanel` to allow a non-FREE or sponsored plan when voice and `platformAi.openai` are configured, without "add your OpenAI key"; verify the panel test
- [x] 5.5 Hide the admin spend page's owner-paid column for periods with none; verify by rendering a period with and without owner-paid rows
- [x] 5.6 Replace the landing tile "Bring your own AI keys" in `HomeClient.tsx` with the self-hosting message, and remove the AI keys strings from `lib/translations.ts` while adding the new banner and test chat strings in every locale; verify `npm run build` and that no translation key is missing in any locale

## 6. Project docs

- [x] 6.1 Rewrite the `CLAUDE.md` "Account spend monitor", "Monthly AI spend cap" and "Owner AI keys" paragraphs and the test-chat 402 sentence: per-plan allowance, no-billing default, no customer keys, `AiCredentials.resolve` still the one door; verify no remaining mention of `account_ai_keys`, `#ai-keys` or the grace period
- [x] 6.2 Update the docs-site billing and troubleshooting pages (`billing/plans-and-usage.md`, `troubleshooting/not-replying.md` in en/es/pt-br) to describe the plan's AI allowance and remove AI keys instructions; verify the docs-site build passes

## 7. Integration checks

- [x] 7.1 Run the backend suite after `mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external`, then `mvn test`; verify green
- [x] 7.2 Run the repo-wide grep for `AiKeyUnavailable|account_ai_keys|ai-keys|platform_ai_grace|openaiApiKey|ProviderKeyErrors|ownKeys|graceUntil` outside `openspec/` and the archive; verify no hits besides the V1 baseline and the V2 migration
- [x] 7.3 Run `openspec validate remove-customer-ai-keys --strict`; verify it passes

## Workflow follow-up

- Archive `byok-ai-keys` with `--skip-specs` (design D8) before or together with this change, so `ai-provider-keys` never reaches the main specs.
- Before the hosted deploy: review accounts in the grace period and set `spend_cap_micros` where needed, confirm the voice agent's `OPENAI_API_KEY` secret, then deploy backend → web → voice agent as in the design's migration plan.
- After the deploy: check `ai_key_removal_notices` counts and `notified_at`, then archive this change.
- A later change drops `ai_key_removal_notices`.
