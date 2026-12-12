# Spec Delta

## MODIFIED Requirements

### Requirement: Channels come first in the spend cap
Supervisor spend on platform keys SHALL count toward the account's monthly platform AI allowance. Once the account has used 50% or more of its allowance and has no working Anthropic key, no proactive model call SHALL run (event wakes, the brief's written part, knowledge-gap reading). Work that makes no model call (counts-only brief, urgent emails) continues. Owner-started turns work until the allowance is used. Accounts on their own Anthropic key, and uncapped accounts, have no 50% rule; the per-day wake budget still applies.

#### Scenario: Half the cap used
- **WHEN** an account without an Anthropic key has spent $1.00 of its $2.00 allowance and a handoff happens
- **THEN** no proactive wake runs, the urgent email is still sent, the WhatsApp agent keeps answering customers, and the owner can still ask the assistant questions in the dashboard

#### Scenario: Brief above half the cap
- **WHEN** the daily brief is due on an account without an Anthropic key that has used 60% of its allowance
- **THEN** a brief with the counts only is posted and emailed, without a model call

#### Scenario: Cap reached
- **WHEN** the account has used its allowance, has no working Anthropic key, and the owner writes in the owner thread
- **THEN** the assistant answers plainly, without a model call, that the free AI allowance is used and an Anthropic key can be added in the AI keys settings

#### Scenario: Own Anthropic key
- **WHEN** an account with its own Anthropic key has used its whole platform allowance and a handoff happens
- **THEN** the proactive wake runs on the owner's key, within the per-day wake budget
