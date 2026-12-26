# Spec Delta

## ADDED Requirements

### Requirement: Try a proposed change
The owner SHALL be able to run the test chat on the text of a waiting instruction proposal of that assistant. The chat SHALL show that it uses unapproved text. It SHALL keep every other test chat rule and SHALL NOT change what customers get.

#### Scenario: Try it
- **WHEN** the owner chooses "Try it" on a waiting instruction proposal and writes as a customer
- **THEN** the answer follows the proposed text, and real customers still get the current one

#### Scenario: Already decided
- **WHEN** the proposal is approved, declined or expired while the owner is trying it
- **THEN** the next message is refused with an explanation and the owner can return to the normal test chat
