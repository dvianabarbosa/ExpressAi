# Proposal

## Why

An account with no paid subscription is treated as the FREE plan everywhere: one assistant and
100 AI replies a month. That suits the hosted service, where FREE is the entry tier of a Stripe
checkout. A self-hosted instance usually has no billing configured. Every account on it is then
stuck at those limits, with upgrade buttons that cannot work, so the open-source release reads as
crippleware. Developers and agencies are the first audience of self-hosting, and the default
should not push them to patch the code before their first real assistant.

## What Changes

- New operator setting `EXPRESSAI_DEFAULT_PLAN` (`FREE`, `BASIC`, `PRO` or `BUSINESS`): the plan
  of an account that has no paid subscription.
- When the setting is unset, the default depends on billing. An instance without billing
  (`BILLING_STRIPE_API_KEY` unset) defaults to `BUSINESS`, which has no limits. An instance with
  billing defaults to `FREE`, so the hosted service behaves exactly as it does today.
- One rule decides an account's **effective plan**: the plan of a subscription row whose plan is
  not FREE, otherwise the instance default. A FREE row (a canceled subscription, or a checkout
  that was started and never paid) counts as having no paid subscription. The bot-count limit, the
  monthly AI-reply quota on WhatsApp and Instagram, and the billing summary all read this one rule.
- The voice paid-plan check also accepts an account whose effective plan is not FREE. Today the
  web app shows the voice switch as allowed for a non-FREE plan while the backend refuses the call.
- The billing summary lists the plans that can be bought through checkout (none without billing).
  The billing page offers only those, instead of a checkout that fails.
- The backend logs the default plan and the reason once at startup. An unknown value stops the
  startup.
- Docs: `configuration.md`, `stripe.md` and `quickstart.md` describe the setting.
  `stripe.md` stops claiming that the dashboard hides plan features without billing.

Not in this change: merging `Plan` with `AccountPlan` (Instagram Lab quotas, which already have
their own settings), new prices or tiers, per-assistant pricing, and the platform AI allowance.

## Capabilities

### New Capabilities
- `account-plans`: what an account's plan is and what it allows: how the effective plan is
  decided, which limits it sets, and how the dashboard shows it and offers upgrades.

### Modified Capabilities
<!-- None: instance-configuration states the principle (settings come from configuration); the
     plan rules belong to the new capability. -->

## Impact

- **Backend**: one plan resolver in `core-application`, used by `CreateBotService`,
  `IngestIncomingWhatsappMessageService`, `IngestIncomingInstagramMessageService` and
  `GetAccountBillingService`. `SpendBudgetService.voicePlanAllowed` gets the same rule. New
  `expressai.plans.default-plan` property in `application.yml`. The `Billing` response gets a
  `checkoutPlans` list.
- **Web app**: `app/dashboard/billing/page.tsx` shows an upgrade button only for a listed plan. `VoiceCallsPanel` needs no change, because it already reads the effective plan
  through the billing summary.
- **Hosted service**: no behavior change while billing stays configured and the setting is unset.
- **Database**: no migration.
- **Docs**: `docs/self-hosting/configuration.md`, `stripe.md`, `quickstart.md`, and `.env.example`.
