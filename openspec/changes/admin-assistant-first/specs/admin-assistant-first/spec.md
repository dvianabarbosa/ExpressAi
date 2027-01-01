## ADDED Requirements

### Requirement: The admin assistant comes first
The dashboard SHALL show one panel that asks for the phone to an account without assistants, before anything else.

#### Scenario: First visit
- **WHEN** a new owner opens the dashboard
- **THEN** they see a field for the WhatsApp number they will manage the business from, which says the number that answers customers is asked later, the consent, and one button

### Requirement: Starting sends one real message
The system SHALL send one approved message to the number given, and SHALL link nothing until its holder accepts and types the code mailed to the account.

#### Scenario: The holder accepts
- **WHEN** the phone that received the message presses "Yes"
- **THEN** a code is mailed to the sign-in address and the chat asks for it, and nothing is linked yet

#### Scenario: The code is typed in the chat
- **WHEN** that phone sends the mailed code within 15 minutes
- **THEN** the phone is linked, the manager introduces itself as their administrator and asks the first setup question

#### Scenario: A wrong code, or another phone
- **WHEN** the code is wrong, expired or sent from another phone
- **THEN** nothing is linked

#### Scenario: A stranger's number
- **WHEN** the holder presses "It wasn't me"
- **THEN** nothing is linked and that number is not invited again

#### Scenario: The request is refused
- **WHEN** the server refuses the number
- **THEN** the reason shows and the number can be changed

### Requirement: The manager guides the setup
Once the assistant exists, the manager SHALL go through how it should answer, the reminders and the tools, one at a time, and every change SHALL keep its usual approval.

#### Scenario: How it should answer
- **WHEN** the owner answers how the assistant should talk to customers
- **THEN** the manager proposes an instructions edit to approve, and then asks about reminders

#### Scenario: Skipping
- **WHEN** the owner skips a step
- **THEN** the manager moves to the next one
