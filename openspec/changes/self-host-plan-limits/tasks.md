# Tasks

Before trusting a per-module test run, install the upstream modules:
`mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external`
(from `backend/`). Run several test classes with commas and
`-Dsurefire.failIfNoSpecifiedTests=false`. A `+` selector runs zero tests and still prints
BUILD SUCCESS.

## 1. The plan resolver

- [x] 1.1 Write `PlanResolverTest` first (core-application, `application/plan/`): the effective plan for no row, a FREE row, a CANCELED-FREE row, a PRO row and a manual BUSINESS row, each with defaults FREE and BASIC. Default resolution: unset + no key = BUSINESS, unset + key = FREE, `pro` = PRO (case-insensitive, trimmed), `PREMIUM` throws an `IllegalStateException` naming `EXPRESSAI_DEFAULT_PLAN` and the four values. `checkoutPlans()`: empty without a key, BASIC/PRO by configured price with one. Verify the test compiles and fails.
- [x] 1.2 Implement `PlanResolver` (`@Service`, `@Value` for `expressai.plans.default-plan`, `expressai.billing.api-key`, `price-basic`, `price-pro`) with the static factory `of(subscriptions, defaultPlan, checkoutPlans)` for hand-built tests and the one-time `[plans] default plan …` INFO log (design D1–D3). Verify that `PlanResolverTest` passes.
- [x] 1.3 Add `plans.default-plan: ${EXPRESSAI_DEFAULT_PLAN:}` under `expressai` in `app-bootstrap/src/main/resources/application.yml`, with a comment pointing to the docs. Verify that the backend boots locally with the setting unset and logs `default plan BUSINESS (billing not configured)`, and that it refuses to boot with `EXPRESSAI_DEFAULT_PLAN=PREMIUM`.

## 2. Limits read the effective plan

- [x] 2.1 `CreateBotService`: replace the `orElse(Plan.FREE)` lookup with `PlanResolver.effectivePlan`. Update `CreateBotServiceTest` to build the resolver with default FREE (existing cases unchanged), and add a case where a second assistant is created when the default is BUSINESS. Verify that `CreateBotServiceTest` passes.
- [x] 2.2 `IngestIncomingWhatsappMessageService` and `IngestIncomingInstagramMessageService`: the monthly quota reads `effectivePlan`. In both test classes keep the existing quota cases on default FREE, and add a case where an account with no subscription and default BUSINESS gets an AI reply past message 100 with no monthly-limit notice. Verify that both test classes pass.
- [x] 2.3 Grep `backend` for `orElse(Plan.FREE)` and verify that the only hits left are in tests or in `PlanResolver` itself.

## 3. Voice agrees with the dashboard

- [x] 3.1 `SpendBudgetService.setPlanResolver(PlanResolver)` and wiring in `SpendConfig`. `voicePlanAllowed` also passes when the owner's effective plan is not FREE (design D4). In `SpendBudgetServiceTest`: `users.plan` FREE, not sponsored, effective plan BUSINESS → allowed; same account with the effective plan FREE → refused; no resolver set → today's rule. Verify that `SpendBudgetServiceTest` passes.

## 4. Billing summary and page

- [x] 4.1 `GetAccountBillingService` reads the plan from `PlanResolver`, and `Billing` gets `checkoutPlans`. `AccountBillingController` serializes it (the Next proxy `app/api/account/billing/route.ts` passes JSON through unchanged). Extend `GetAccountBillingServiceTest`: with no subscription and default BUSINESS, the summary shows BUSINESS, unlimited limits, all features and empty `checkoutPlans`. With billing, it shows FREE and `["BASIC","PRO"]`. Verify that the test passes.
- [x] 4.2 Add a `StartSubscriptionCheckoutServiceTest` case: with no prices configured, `start(user, BASIC)` throws and `subscriptions.save` is never called. Verify that the test passes without a production change.
- [x] 4.3 `frontend/app/dashboard/billing/page.tsx`: add `checkoutPlans` to the type. Each upgrade button needs its plan in the list, and the upgrade note and the `?upgrade=` auto-checkout respect it too (design D5). Verify with `npm run lint` and a type check in `frontend/`. Then check by hand against a local backend: with billing unset the page shows BUSINESS usage and no upgrade button. With only `BILLING_STRIPE_API_KEY` and `price-basic` set, a FREE account sees only the Básico button.

## 5. Documentation

- [x] 5.1 `docs/self-hosting/configuration.md`: add `EXPRESSAI_DEFAULT_PLAN` (values, how it behaves when unset, "set it to FREE explicitly on an instance that sells plans") to the settings table and the "What turns on when" section. `.env.example`: add a commented `EXPRESSAI_DEFAULT_PLAN=`. Verify that the variable name matches `application.yml`.
- [x] 5.2 `docs/self-hosting/stripe.md`: replace "Without them the dashboard hides the payment and plan features" with the real behavior (without billing, no upgrade buttons and accounts get the default plan). `docs/self-hosting/quickstart.md` §5: one line saying accounts are unlimited by default without billing, with a link to the setting. Verify by reading both pages against spec `account-plans`.

## 6. Integration check

- [x] 6.1 Run the full core-application and adapter-web test suites (after the install step above) and verify they pass. Then start the compose stack with billing unset, sign up, create two assistants and open the billing page. Verify both assistants exist and no upgrade button shows.

## Workflow follow-up

- Hosted service: add `EXPRESSAI_DEFAULT_PLAN=FREE` to the operator's backend env before deploying this change.
- Archive the change after review and deploy, and verify that `openspec/specs/account-plans/spec.md` is created with its Purpose.
