# Spec Delta

## Purpose

Lets each account pay for its own AI. The owner adds their own Anthropic, OpenAI and Gemini keys,
and the platform pays only a small monthly allowance per account on its own keys.

## ADDED Requirements

### Requirement: Owner adds their own AI provider keys
An owner SHALL be able to add, replace and remove one API key per provider (Anthropic, OpenAI, Gemini) for their account. The keys SHALL apply to every assistant of that account. Only the account's owner SHALL manage them.

#### Scenario: Key added
- **WHEN** an owner saves an Anthropic key in the AI keys settings
- **THEN** the settings show Anthropic as connected, with the key's last four characters

#### Scenario: Shared by every assistant
- **WHEN** an account with two assistants has an Anthropic key
- **THEN** both assistants' Anthropic calls use that key

#### Scenario: Key removed
- **WHEN** an owner removes their OpenAI key
- **THEN** OpenAI calls for that account go back to the platform allowance

### Requirement: A key is tested before it is saved
A key SHALL be tested with one call to its provider that costs nothing before it is saved. A key the provider rejects SHALL NOT be saved, and the owner SHALL see the reason. An existing key SHALL stay in place when its replacement fails the test.

#### Scenario: Typo in the key
- **WHEN** an owner pastes an Anthropic key that Anthropic rejects as invalid
- **THEN** nothing is saved and the settings say the key was rejected by Anthropic

#### Scenario: Provider unreachable during the test
- **WHEN** the provider cannot be reached while a key is being tested
- **THEN** nothing is saved and the owner is asked to try again

### Requirement: The owner's key is used whenever it exists
A paid call for an assistant SHALL use its account's own key for that provider whenever one is saved and not marked failing. Calls made with the owner's key SHALL NOT count toward the platform allowance and SHALL NOT be refused by it.

#### Scenario: Allowance used, own key present
- **WHEN** an account has used its whole platform allowance and has an Anthropic key, and a customer writes on WhatsApp
- **THEN** the assistant answers using the owner's Anthropic key

#### Scenario: Spend recorded with who paid
- **WHEN** a call is made with the owner's key
- **THEN** the spend ledger records it as paid by the owner, and the admin spend page shows it apart from platform spend

### Requirement: The platform allowance is the same on every plan
Calls made with platform keys SHALL be capped per account per calendar month by one allowance (default $2), whatever the account's plan. Subscriptions SHALL NOT raise the allowance. A negative per-account override SHALL keep an account uncapped on platform keys.

#### Scenario: PRO account without keys
- **WHEN** a PRO account outside its notice period has used $2 of platform AI this month and has no Anthropic key
- **THEN** its assistants make no further Anthropic calls on platform keys until the 1st

#### Scenario: Sponsored account
- **WHEN** an operator has set an account's cap override to a negative value
- **THEN** that account's calls use platform keys without a cap, as before this change

### Requirement: Without an Anthropic key the assistant stops at the allowance
When the allowance is used and the account has no working Anthropic key, every Anthropic-backed feature SHALL behave as the monthly cap does today. The owner-facing message SHALL say to add an Anthropic key, and the customer-facing notice SHALL never mention money or keys.

#### Scenario: Customer writes after the allowance
- **WHEN** the allowance is used, there is no Anthropic key, and a customer writes on WhatsApp
- **THEN** the customer gets the existing notice once in that conversation this month, and no model call is made

#### Scenario: Owner writes after the allowance
- **WHEN** the allowance is used, there is no Anthropic key, and the owner writes on the owner thread
- **THEN** the assistant replies, without a model call, that the free AI allowance is used and an Anthropic key can be added in the AI keys settings

### Requirement: OpenAI and Gemini are optional
When the allowance is used and the account has no working key for OpenAI or Gemini, only that provider's features SHALL stop, each with a clear message. Everything on other providers SHALL keep working.

#### Scenario: Voice note without OpenAI
- **WHEN** the allowance is used, the account has an Anthropic key but no OpenAI key, and a customer sends a voice note
- **THEN** the voice note is not transcribed, and the customer is asked to write the message as text, which the assistant then answers

#### Scenario: Instagram Lab without Gemini
- **WHEN** the allowance is used, the account has no Gemini key, and the owner opens Instagram Lab
- **THEN** AI image designs show they need a Gemini key, and template designs can still be generated with the Anthropic key

### Requirement: Voice calls need a paid plan and an OpenAI key
Voice calls SHALL be available only to accounts on a paid plan with a working OpenAI key, or to sponsored accounts. A call SHALL run its OpenAI models on the owner's key. Without either condition, the voice-calls switch SHALL say what is missing, and an incoming call SHALL get the fallback line.

#### Scenario: FREE account
- **WHEN** an owner on the FREE plan opens the voice-calls settings
- **THEN** the switch cannot be turned on and says a paid plan is needed

#### Scenario: Paid account, OpenAI key removed
- **WHEN** a paid account with voice calls on removes its OpenAI key and a customer calls
- **THEN** the call gets the fallback line and ends, and the voice settings say an OpenAI key is needed

#### Scenario: Call on the owner's key
- **WHEN** a paid account with an OpenAI key receives a call
- **THEN** the call's model runs on the owner's OpenAI key, and the call's spend is recorded as paid by the owner

### Requirement: A failing key never falls back to platform keys
When a provider refuses the owner's key at call time (revoked, invalid, out of credit), that call SHALL NOT be retried with a platform key. The key SHALL be marked failing and the owner told by email once and by a banner. That provider's features SHALL then behave as if there were no key and the allowance were spent, until the owner replaces the key.

#### Scenario: Key revoked
- **WHEN** an owner revokes their Anthropic key at Anthropic and a customer writes
- **THEN** no platform key is used, the customer gets the notice, the owner gets one email saying the Anthropic key stopped working, and the AI keys settings show it as failing

#### Scenario: Key replaced
- **WHEN** the owner saves a new Anthropic key that passes the test
- **THEN** the failing mark is cleared and the next customer message is answered with the new key

### Requirement: Owner keys never reach logs or responses
An owner's key SHALL never appear in application logs, API responses, the dashboard, emails or error messages. Only the provider, the status and the last four characters SHALL be shown.

#### Scenario: Listing keys
- **WHEN** the owner opens the AI keys settings
- **THEN** the response contains each provider's status and last four characters, and no full key

#### Scenario: Provider error logged
- **WHEN** a call made with the owner's key fails and the error is logged
- **THEN** the log line contains the provider, status code and bounded error text, and no key

### Requirement: Existing accounts get notice before the allowance applies
Accounts that are uncapped on platform keys when this change ships, and that have no negative override, SHALL keep that behaviour for 30 days after the deploy. During those days they SHALL get one email at the start and one a week before the end, plus a dashboard banner, telling them to add their AI keys by the date.

#### Scenario: Paid account during the notice
- **WHEN** a BASIC account that was uncapped before the deploy is in its 15th day of notice and has no keys
- **THEN** its assistants keep answering on platform keys, and the dashboard shows the date from which its own Anthropic key is needed

#### Scenario: Notice ends
- **WHEN** the notice period has ended and the account still has no Anthropic key
- **THEN** the account is on the same $2 allowance as every other account

#### Scenario: New account
- **WHEN** an account is created after the deploy
- **THEN** it has no notice period and the allowance applies from the start

### Requirement: Cap emails and banner point to AI keys
The 80% and 100% allowance emails and the dashboard banner SHALL explain that the platform allowance is free, and SHALL link to the AI keys settings. They SHALL NOT be sent or shown for spend made with the owner's own keys.

#### Scenario: 100% reached
- **WHEN** an account without an Anthropic key uses its whole allowance
- **THEN** the owner gets the 100% email, which links to the AI keys settings and says the assistant resumes as soon as a key is added

#### Scenario: Owner on own keys
- **WHEN** an account with all three keys spends $30 in a month on its own keys
- **THEN** no allowance email is sent and no allowance banner is shown
