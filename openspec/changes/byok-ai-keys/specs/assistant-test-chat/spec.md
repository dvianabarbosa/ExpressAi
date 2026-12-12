# Spec Delta

## MODIFIED Requirements

### Requirement: Metered and capped like customer chat
Every test chat model call SHALL be recorded as spend attributed to the assistant. A call made with platform keys SHALL count toward the account's monthly platform AI allowance; a call made with the owner's own Anthropic key SHALL NOT. When the allowance is used and the account has no working Anthropic key, the test chat SHALL make no model call and SHALL tell the owner to add an Anthropic key.

#### Scenario: Cap reached
- **WHEN** the owner's account has used its platform AI allowance, has no working Anthropic key, and the owner sends a test message
- **THEN** no model call is made and the test chat says the free AI allowance is used, with a link to the AI keys settings

#### Scenario: Own Anthropic key
- **WHEN** the owner's account has used its platform AI allowance, has an Anthropic key, and the owner sends a test message
- **THEN** the test chat answers using the owner's key

#### Scenario: Spend attributed
- **WHEN** a test message is answered
- **THEN** the admin spend page attributes that call's cost to the assistant, not to "unattributed"
