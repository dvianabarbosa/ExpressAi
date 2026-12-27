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
