# Spec Delta

## ADDED Requirements

### Requirement: The operator supplies manager numbers
The operator SHALL be able to add, assign, unassign and remove manager numbers. Nobody else SHALL see the list. A number open in the WhatsApp Business app, used by an assistant, or not confirmed by Meta SHALL be refused.

#### Scenario: Number open in a phone app
- **WHEN** the operator adds a number that is also on the WhatsApp Business app
- **THEN** it is refused with the reason

#### Scenario: Customer opens the operator page
- **WHEN** an account that is not an operator calls any of these operations
- **THEN** it is refused

### Requirement: An account has its own manager number
A number SHALL serve at most its capacity of accounts, one by default. An account without a number SHALL get a free one, or wait until there is one.

#### Scenario: Free number
- **WHEN** a new account opens its account page and a number is free
- **THEN** that number is given to it and shown

#### Scenario: Two accounts and one free number
- **WHEN** two accounts ask at the same time
- **THEN** exactly one gets it and the other waits

#### Scenario: No free number
- **WHEN** no number is free
- **THEN** the account is told its number is being prepared and the operator is told once

### Requirement: Numbers and accounts stay apart
A linked phone SHALL only manage its own account and only through the number that serves it. Replies, alerts and reports SHALL leave from that number.

#### Scenario: Writing to another account's number
- **WHEN** a phone linked to account A writes to the manager number of account B
- **THEN** it reaches neither account's assistants and learns nothing about B

### Requirement: A shared settings number serves its own account
When the settings number is shared with an assistant, it SHALL serve only the account that owns that assistant, and that account SHALL NOT be moved to another number.

#### Scenario: A customer with their own manager number writes to the shared number
- **WHEN** a phone linked on another manager number writes to the shared number
- **THEN** the assistant there answers it like any other contact

#### Scenario: Another account linked there earlier
- **WHEN** that phone writes to the shared number
- **THEN** it is unlinked and told where to go, and nobody else receives the message
