# Spec Delta

## Purpose

Decides which plan an owner account is on and what that plan allows: how many assistants, how
many AI replies a month, whether voice calls are allowed, and how the dashboard shows the plan and
offers upgrades. It works the same on the hosted service and on a self-hosted instance with no
billing configured.

## ADDED Requirements

### Requirement: An account without a paid subscription gets the instance default plan
An account's effective plan SHALL be the plan of its subscription when that plan is not FREE. Otherwise it SHALL be the instance default plan. A FREE subscription (a canceled one, or a checkout that was started and never paid) counts the same as no subscription.

#### Scenario: Paid subscriber
- **WHEN** an account has an active PRO subscription and the instance default is FREE
- **THEN** the account's effective plan is PRO

#### Scenario: No subscription on an instance with an unlimited default
- **WHEN** an account has no subscription and the instance default is BUSINESS
- **THEN** the account's effective plan is BUSINESS

#### Scenario: Canceled subscription
- **WHEN** an account's subscription was canceled, so its plan was set back to FREE, and the instance default is BASIC
- **THEN** the account's effective plan is BASIC

#### Scenario: A manually granted plan
- **WHEN** an operator has set an account's subscription plan to BUSINESS by hand and the instance default is FREE
- **THEN** the account's effective plan is BUSINESS

### Requirement: The default plan comes from configuration and follows billing when unset
The instance default plan SHALL come from the operator setting `EXPRESSAI_DEFAULT_PLAN` (`FREE`, `BASIC`, `PRO`, `BUSINESS`, case-insensitive). When the setting is unset or blank, the default SHALL be BUSINESS if billing is not configured and FREE if it is. Billing counts as configured when its Stripe API key is set.

#### Scenario: Self-hosted instance without billing
- **WHEN** an instance has no billing Stripe key and no default plan setting
- **THEN** the default plan is BUSINESS, so accounts have no assistant or monthly reply limit

#### Scenario: Hosted service with billing
- **WHEN** an instance has a billing Stripe key and no default plan setting
- **THEN** the default plan is FREE, and every account behaves as it did before this change

#### Scenario: Agency sets a cap without billing
- **WHEN** an instance has no billing Stripe key and the default plan setting is BASIC
- **THEN** accounts without a paid subscription get one assistant and 1 000 AI replies a month

### Requirement: An unknown default plan stops the startup
When the default plan setting holds a value that is not a plan name, the backend SHALL refuse to start and name the setting and the accepted values. At startup it SHALL log the default plan in use and why: set by the operator, no billing, or billing configured.

#### Scenario: A typo in the setting
- **WHEN** the backend starts with `EXPRESSAI_DEFAULT_PLAN=PREMIUM`
- **THEN** startup fails with an error naming `EXPRESSAI_DEFAULT_PLAN` and the four accepted values

#### Scenario: Startup log
- **WHEN** the backend starts with no billing key and no default plan setting
- **THEN** it logs once that the default plan is BUSINESS because billing is not configured

### Requirement: Plan limits use the effective plan
The assistant-count limit and the monthly AI-reply quota (shared by WhatsApp and Instagram) SHALL be read from the account's effective plan. An unlimited value SHALL mean no limit is checked.

#### Scenario: Creating a second assistant on a self-hosted instance
- **WHEN** an account with no subscription on an instance whose default is BUSINESS creates its second assistant
- **THEN** the assistant is created

#### Scenario: Monthly quota on the hosted service
- **WHEN** an account with no subscription on an instance whose default is FREE receives its 101st customer message of the month
- **THEN** the message is stored, the customer gets the monthly-limit notice once, and no AI reply is generated, as before this change

#### Scenario: No quota on an unlimited plan
- **WHEN** an account whose effective plan is BUSINESS receives any number of customer messages in a month
- **THEN** every message goes through the normal AI reply path and none is held back by the monthly quota

### Requirement: Voice calls accept any effective plan other than FREE
The paid-plan check for voice calls SHALL accept an account whose effective plan is not FREE, as well as the accounts it accepts today. The dashboard and the backend SHALL agree on whether an account's plan allows voice calls.

#### Scenario: Self-hosted account with an unlimited default
- **WHEN** an account with no subscription on an instance whose default is BUSINESS starts a voice call, and it has its own OpenAI key
- **THEN** the plan check passes and the call proceeds

#### Scenario: Hosted free account
- **WHEN** an account with no subscription and no sponsorship on an instance whose default is FREE starts a voice call
- **THEN** the call is refused for the plan, and the voice panel shows that a paid plan is needed, as before this change

### Requirement: The billing page shows the effective plan and offers checkout only when it works
The billing summary SHALL report the effective plan with its limits and features, and SHALL list the plans that can be bought through checkout: none without billing, otherwise each plan that has a configured price. The billing page SHALL offer an upgrade only to a listed plan above the effective plan.

#### Scenario: Instance without billing
- **WHEN** an owner on an instance without billing opens the billing page
- **THEN** the page shows the effective plan and usage, and shows no upgrade button

#### Scenario: Instance with billing
- **WHEN** an owner whose effective plan is FREE opens the billing page on an instance with billing
- **THEN** the page shows the upgrade buttons, as before this change

#### Scenario: Only one price configured
- **WHEN** an instance has billing with a price for BASIC and none for PRO, and an owner on FREE opens the billing page
- **THEN** the page offers the upgrade to BASIC only

#### Scenario: Checkout requested without billing
- **WHEN** a client asks the checkout endpoint for a plan on an instance without billing
- **THEN** the request is refused with a clear error, and no subscription row is created or changed
