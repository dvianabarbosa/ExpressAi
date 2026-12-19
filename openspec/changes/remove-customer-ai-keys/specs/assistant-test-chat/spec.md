# Spec Delta

## MODIFIED Requirements

### Requirement: Metered and capped like customer chat
Every test chat model call SHALL be recorded as spend attributed to the assistant and SHALL count toward the account's monthly AI allowance. When the allowance is used, the test chat SHALL make no model call, SHALL tell the owner the monthly AI allowance is used, and SHALL link to the billing page.

#### Scenario: Cap reached
- **WHEN** the owner's account has used its monthly AI allowance and the owner sends a test message
- **THEN** no model call is made, and the test chat says the monthly AI allowance is used, with a link to the billing page

#### Scenario: Spend attributed
- **WHEN** a test message is answered
- **THEN** the admin spend page attributes that call's cost to the assistant, not to "unattributed"
