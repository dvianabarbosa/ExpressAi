# Spec Delta

## Purpose

Defines the monthly AI allowance each account gets on the instance's own provider keys: how the
amount is decided, what counts toward it, and what owners and their customers see once it is used.

## ADDED Requirements

### Requirement: Every paid AI call uses the instance's keys
Every paid AI call (Anthropic, OpenAI, Gemini, voice calls included) SHALL use the provider keys
configured for the instance. No owner SHALL be able to supply a key that a call uses instead.

#### Scenario: Customer reply
- **WHEN** an assistant answers a customer on WhatsApp
- **THEN** the model call is made with the instance's Anthropic key and recorded as paid by the platform

#### Scenario: Voice call
- **WHEN** a customer calls an assistant whose account may take calls
- **THEN** the call's voice model runs on the instance's OpenAI key, and the backend sends no API key to the voice agent

#### Scenario: AI keys endpoint gone
- **WHEN** a client calls the former `/api/account/ai-keys` endpoints
- **THEN** the backend answers 404 and stores nothing

### Requirement: Each plan has its own monthly allowance
An account's monthly AI allowance SHALL be the amount configured for its effective plan. FREE,
BASIC, PRO and BUSINESS SHALL each have their own setting. A plan with no setting SHALL use the
FREE amount, so no plan is uncapped by accident.

#### Scenario: PRO account
- **WHEN** a PRO account's AI spend this calendar month reaches the PRO allowance
- **THEN** the account has used its allowance, whatever the FREE or BASIC amounts are

#### Scenario: Plan without a setting
- **WHEN** a plan is added with no allowance setting
- **THEN** its accounts get the FREE allowance

### Requirement: No allowance by default on an instance without billing
On an instance without billing configured, accounts SHALL have no AI allowance unless the operator
sets one. An operator SHALL be able to set allowances on such an instance, and they then apply as
on any other instance.

#### Scenario: Self-hosted instance, nothing set
- **WHEN** an instance has no billing Stripe key and no allowance settings, and an account spends $50 of AI this month
- **THEN** the account keeps answering and no cap email is sent

#### Scenario: Self-hosted instance with a cap
- **WHEN** an instance has no billing Stripe key and the operator sets the BUSINESS allowance to $20
- **THEN** a BUSINESS account stops at $20 of AI spend that month

#### Scenario: Hosted service
- **WHEN** an instance has billing configured and no allowance settings
- **THEN** every plan gets its default allowance

### Requirement: The operator can sponsor or cap one account
A per-account override SHALL take precedence over the plan's allowance: a negative value means
uncapped, and a positive value is that account's allowance.

#### Scenario: Sponsored account
- **WHEN** an account has a negative override and has spent more than its plan's allowance
- **THEN** it keeps answering, and no cap email is sent

#### Scenario: Custom amount
- **WHEN** a FREE account has a $10 override
- **THEN** it stops at $10 of AI spend that month, not at the FREE amount

### Requirement: What counts toward the allowance
The allowance SHALL count the measured cost of every paid AI call attributed to the account's
assistants in the current calendar month, plus voice-call minutes priced per minute. Estimated
backfill rows and calls recorded before this change as paid by the owner SHALL NOT count.

#### Scenario: Voice minutes
- **WHEN** a BUSINESS account has $10 of chat spend and 20 minutes of calls this month
- **THEN** its used allowance is $10 plus 20 minutes at the configured per-minute price

#### Scenario: Old owner-paid rows
- **WHEN** an account has calls recorded before this change as paid with its own key
- **THEN** those calls do not count toward its allowance

### Requirement: AI stops when the allowance is used
Once an account has used its allowance, no new paid AI call SHALL start for its assistants until
the next calendar month or until the allowance grows. Customers SHALL get one notice per
conversation per month, the owner thread SHALL answer plainly without a model call, and the
test chat SHALL refuse.

#### Scenario: Customer writes after the allowance
- **WHEN** a customer writes to an assistant whose account has used its allowance
- **THEN** no model call is made, and the customer gets the cap notice once in that conversation this month

#### Scenario: Owner writes after the allowance
- **WHEN** the owner writes in the owner thread after the allowance is used
- **THEN** the assistant answers, without a model call, that the monthly AI allowance is used and links to the billing page

#### Scenario: Upgrade during the month
- **WHEN** an account that has used its BASIC allowance upgrades to PRO
- **THEN** its assistants answer again once the spend is below the PRO allowance, within a minute

### Requirement: Voice calls need a plan other than FREE
A voice call SHALL be taken only for an account whose effective plan is not FREE or that is
sponsored, and only while its allowance is not used. A refused call SHALL hear the agent's
fallback line.

#### Scenario: FREE account
- **WHEN** a customer calls an assistant on a FREE, unsponsored account
- **THEN** the agent says its fallback line and no voice model runs

#### Scenario: Allowance used
- **WHEN** a customer calls an assistant on a PRO account that has used its allowance
- **THEN** the agent says its fallback line and no voice model runs

### Requirement: The owner is told before and when the allowance runs out
The owner SHALL get one email at 80 % and one at 100 % of the allowance each month, and the
dashboard SHALL show a banner once the allowance is used. Both SHALL point to the billing page's
plans, not to AI keys settings. Uncapped and sponsored accounts get neither.

#### Scenario: 100 % reached
- **WHEN** a BASIC account reaches its allowance
- **THEN** the owner gets one email linking to the billing page, and the dashboard banner says the monthly AI allowance is used

#### Scenario: Uncapped account
- **WHEN** an account on an instance without billing spends any amount
- **THEN** no allowance email or banner is shown
