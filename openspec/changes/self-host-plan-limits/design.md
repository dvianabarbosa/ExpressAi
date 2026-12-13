# Design

## Context

The reasons are in proposal.md and the requirements in `specs/account-plans/spec.md`.

What exists today:
- **Four places copy the same line**:
  `subscriptions.findByUserId(owner).map(Subscription::plan).orElse(Plan.FREE)`. They are
  `CreateBotService.enforceBotLimit` (assistant count), `IngestIncomingWhatsappMessageService`
  (:682) and `IngestIncomingInstagramMessageService` (:194) (the monthly reply quota), and
  `GetAccountBillingService.forUser` (the billing summary the web app reads).
- **`PlanFeature` gates nothing yet.** It is only listed in the billing summary, so it needs no
  extra work.
- **A FREE subscription row is normal.** `StartSubscriptionCheckoutService` saves one to remember
  the Stripe customer before payment. `HandleStripeSubscriptionWebhookService` sets the row back
  to FREE / CANCELED when a subscription is deleted. Manual plan grants are rows with a paid plan.
- **Voice reads the other plan system.** `SpendBudgetService.voicePlanAllowed` refuses
  `users.plan = 'FREE'` (`AccountPlan`) unless the account is sponsored. `VoiceCallsPanel` reads
  `billing.plan` from the summary, which is the `Plan` system. The two only agree today because
  both default to FREE.
- **Checkout without billing already fails safely.** A blank price throws
  `IllegalArgumentException` before any row is touched. A price without an API key throws in
  `createCustomer` before `subscriptions.save`. The billing page still shows the buttons.
- **Configuration**: billing is `expressai.billing.{api-key,price-basic,price-pro}`.
  Core-application services read settings with `@Value`, as `StartSubscriptionCheckoutService`
  does.

## Goals / Non-Goals

**Goals:**
- One place decides the effective plan. No caller keeps its own `orElse(Plan.FREE)`.
- With billing configured and the setting unset, behavior stays identical, which tests prove.

**Non-Goals:**
- Changing `AccountPlan`, `users.plan`, the Instagram Lab quotas or the spend-cap plan map. Those
  are keyed by `users.plan` and already have their own settings.
- Writing the default into the database. Changing the setting takes effect on restart, and
  nothing has to be backfilled.

## Decisions

### D1. One resolver service, `PlanResolver`, in core-application

`PlanResolver.effectivePlan(UserId)` returns the subscription's plan when it is not FREE,
otherwise the instance default. It also exposes `defaultPlan()` and `checkoutPlans()`. The four
callers depend on it instead of on `SubscriptionRepository` for the plan. `GetAccountBillingService`
keeps its other dependencies.

It is constructor-injected. Hand-built tests use a static factory,
`PlanResolver.of(subscriptions, Plan.FREE, Set.of())`, so existing tests keep today's behavior by
saying so in one line.

- *Alternative: a domain method on `Subscription`.* Rejected: the default comes from
  configuration, and the "no row" case has no `Subscription` to call it on.
- *Alternative: setter injection with a FREE fallback*, the pattern used for optional
  dependencies like `UsageMeter`. Rejected: the plan is not optional. A caller that silently fell
  back to FREE would bring back the bug this change fixes.
- *Name*: not `AccountPlanResolver`, because `AccountPlan` is the other enum.

### D2. A FREE row counts as no paid subscription

This makes canceled subscribers and unpaid checkouts fall back to the default, so an agency that
sets BASIC as its default doesn't see a canceled customer drop below it. On the hosted service the
default is FREE, so the result is the same as today.

- *Alternative: only "no row" uses the default.* Rejected: a self-hosted instance that ever had
  billing configured would keep a FREE limit on every account that once opened checkout.

### D3. Resolving the default at startup

`expressai.plans.default-plan: ${EXPRESSAI_DEFAULT_PLAN:}`. In the resolver's constructor:

1. A non-blank value is parsed with `Plan.valueOf(trim().toUpperCase(Locale.ROOT))`. On failure
   it throws `IllegalStateException("EXPRESSAI_DEFAULT_PLAN must be one of FREE, BASIC, PRO,
   BUSINESS; got …")`, which stops the Spring context.
2. Blank and `expressai.billing.api-key` blank gives BUSINESS.
3. Blank with the key set gives FREE.

It logs one INFO line, `[plans] default plan BUSINESS (billing not configured)`, or `(set by
EXPRESSAI_DEFAULT_PLAN)`, or `(billing configured)`.

`checkoutPlans()` is empty when the API key is blank. Otherwise it holds BASIC if `price-basic` is
set and PRO if `price-pro` is set. This is the same rule `StartSubscriptionCheckoutService.priceFor`
uses, so the page never offers a plan the endpoint would refuse.

- *Alternative: decide "billing configured" from the webhook secret or the prices.* Rejected: the
  API key is what `StripeBillingGatewayImpl.requireApiKey` checks, and `stripe.md` already says
  "Billing is on as soon as `BILLING_STRIPE_API_KEY` is set".

### D4. Voice uses the effective plan too

`SpendBudgetService` is built by hand in configuration with a long constructor. It gets the
resolver through a setter, `setPlanResolver`. When the resolver is present,
`voicePlanAllowed(botId)` also returns true if the bot owner's effective plan is not FREE.
`voiceAccount` already carries the owner's id. Without the resolver (hand-built tests) the rule is
unchanged.

The existing `users.plan` / sponsored branch stays as it is. Accounts allowed today stay allowed.

- *Alternative: switch voice to the `Plan` system only.* Rejected for this change: it could take
  voice away from accounts allowed today through `users.plan`. Merging the two plan systems is
  its own change.

### D5. Billing summary and page

`GetAccountBillingUseCase.Billing` gets `List<String> checkoutPlans`, and the Next proxy passes it
through. On `app/dashboard/billing/page.tsx` the BASIC button needs `rank < 1` and BASIC in
`checkoutPlans`, and the PRO button needs `rank < 2` and PRO in `checkoutPlans`. When neither is
offered, the "secure card payment" note is hidden too. The `?upgrade=` landing redirect checks the
same list before posting to checkout.

The checkout endpoint is unchanged. It already refuses a plan with no price before touching a
row. A test pins that behavior (spec: "Checkout requested without billing").

## Risks / Trade-offs

- [The hosted service loses its billing key by mistake (env file not rendered) and silently
  becomes unlimited.] → The startup log names the reason.
  `docs/self-hosting/configuration.md` recommends setting `EXPRESSAI_DEFAULT_PLAN=FREE` explicitly
  on any instance that sells plans. The operator's own `backend.env` should set it before this
  ships.
- [An agency sets a default plan above what it charges for.] → That is the operator's choice.
  The setting is documented as "the plan of every account without a paid subscription".
- [`users.plan` and the effective plan keep diverging for the spend cap and the Instagram Lab.]
  → Out of scope. Recorded as a non-goal here, and the merge comes in a later change.

## Migration Plan

No schema change. Deploy order for the hosted service: add `EXPRESSAI_DEFAULT_PLAN=FREE` to the
backend env, then deploy. To roll back, redeploy the previous image; the setting is ignored by
older builds.
