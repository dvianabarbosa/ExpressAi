## ADDED Requirements

### Requirement: The admin assistant comes first
The dashboard SHALL show the admin assistant and the phone to an account without assistants, before anything else.

#### Scenario: First visit
- **WHEN** a new owner opens the dashboard
- **THEN** they see the admin assistant, a field for their business number and the consent, with a button that does the same as the drag

### Requirement: The drop sends one real message
The system SHALL send one approved message to the number given, and SHALL link nothing until its holder answers.

#### Scenario: The holder accepts
- **WHEN** the phone that received the message presses "Yes"
- **THEN** the phone is linked and the manager asks the first setup question

#### Scenario: A stranger's number
- **WHEN** the holder presses "It wasn't me"
- **THEN** nothing is linked and that number is not invited again
