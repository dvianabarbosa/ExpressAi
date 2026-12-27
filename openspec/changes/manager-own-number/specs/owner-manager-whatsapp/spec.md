# Spec Delta

## ADDED Requirements

### Requirement: Per-assistant links give way to the manager number
Where the instance has a manager number, the dashboard SHALL offer only account linking. Existing per-assistant links SHALL keep working until removed, except that confirming an account link SHALL remove the per-assistant links of the same phone in that account.

#### Scenario: Same phone moves over
- **WHEN** an owner whose phone is linked to assistant A links that phone to the account
- **THEN** the link to A is removed and A is managed through the manager number

#### Scenario: Employee's phone
- **WHEN** another phone is linked to assistant A and the owner links theirs to the account
- **THEN** the other phone keeps managing A and receiving its alerts

### Requirement: Isolate per-assistant management
The system SHALL protect verified owner messages from customer relay and keep owner-thread context out of customer voice prompts. It SHALL check verification generations at execution and delivery admission.

#### Scenario: Owner sends a question and calls
- **WHEN** the verified owner writes a management question and later starts a voice call
- **THEN** no customer relay receives the question and voice receives no owner history, memory or supervisor note

#### Scenario: Confirmation waits behind revocation
- **WHEN** unlink or a new code invalidates a token while confirmation waits for the bot
- **THEN** confirmation cannot consume the replacement or restore access

#### Scenario: A former owner schedules a customer reminder
- **WHEN** a customer reminder is created on a former admin thread
- **THEN** it follows the customer automation rules while owner reminders still require live authority
