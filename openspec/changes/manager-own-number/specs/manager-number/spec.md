# Spec Delta

## ADDED Requirements

### Requirement: An instance can have one manager number
The operator SHALL be able to configure one WhatsApp number as the manager for every account. Without it the manager SHALL be offered as before. No assistant SHALL be connectable to that number, except one named by the operator to share it.

#### Scenario: Not configured
- **WHEN** the instance has no manager number
- **THEN** linking and managing work per assistant, as before

#### Scenario: Assistant on the manager's number
- **WHEN** an owner tries to connect the manager's number to an assistant
- **THEN** it is refused

### Requirement: One assistant can share the manager number
When the operator names an assistant for it, that assistant SHALL keep answering every phone that is not linked, as on any other number. A linked phone SHALL always reach the manager and never that assistant. Its chat with the manager SHALL NOT enter that assistant's inbox.

#### Scenario: New visitor
- **WHEN** an unknown phone asks for prices on a shared number
- **THEN** the assistant answers as before, and nothing about linking is sent

#### Scenario: Linking on a shared number
- **WHEN** an unknown phone sends its code there
- **THEN** linking starts and the assistant does not answer

#### Scenario: After unlinking
- **WHEN** a phone unlinks and writes again
- **THEN** the assistant answers it as any other visitor

### Requirement: A phone is linked to an account
An owner SHALL link one phone to their account by sending a one-time code from it to the manager number and accepting the confirmation emailed to their login address. A phone SHALL belong to at most one account. Linking SHALL NOT require any assistant to have WhatsApp connected.

#### Scenario: Link
- **WHEN** the owner opens the chat from the dashboard, sends the prefilled code and accepts the email
- **THEN** the phone manages that account's assistants

#### Scenario: Not confirmed
- **WHEN** a valid code is sent and the email is not accepted
- **THEN** the phone has no access

#### Scenario: Phone of another account
- **WHEN** a phone linked to account A sends a valid code of account B
- **THEN** nothing changes and it is told to unlink first

#### Scenario: Guessing
- **WHEN** a phone sends ten wrong codes within an hour
- **THEN** no code from it is accepted for the rest of that hour

### Requirement: Manager messages stay private after unlinking
A message handled by the manager SHALL never reach an assistant, its integrations or its inbox, even if the phone is later unlinked and the message or its history is delivered again. An action requested before unlinking SHALL NOT run after it.

#### Scenario: Redelivery after unlinking
- **WHEN** a phone unlinks and WhatsApp delivers one of its earlier manager messages again
- **THEN** no assistant or integration receives it

#### Scenario: Unlinked during an answer
- **WHEN** a phone is unlinked while the manager is preparing an action
- **THEN** the action does not run

### Requirement: A linked phone reaches only its own account
Every message, button and list choice at the manager number SHALL act only on assistants owned by the account linked to the sending phone. Owner messages SHALL be sent only to the phone linked at that moment.

#### Scenario: Another account's button
- **WHEN** a phone sends the approval or choice of an assistant of another account
- **THEN** nothing happens and nothing about it is revealed

#### Scenario: Unlinked
- **WHEN** the phone is unlinked, from the dashboard or with `/unlink`
- **THEN** its reminders, background tasks and waiting actions end, and it is treated as unknown

### Requirement: The owner chooses the assistant
With one assistant the manager SHALL use it without asking. With several it SHALL ask, remember the choice, and name the assistant on every message and approval. The owner SHALL be able to change it at any time.

#### Scenario: First question with two assistants
- **WHEN** the owner of two assistants writes a question before choosing
- **THEN** they get a list, and the question is answered after they choose

#### Scenario: Approval after switching
- **WHEN** an action of assistant A is waiting, the owner switches to B and approves it
- **THEN** it runs for A

#### Scenario: No assistant yet
- **WHEN** the account has no assistant
- **THEN** a fixed reply links to the dashboard to create one

### Requirement: Unknown phones cost nothing
Unless an assistant shares the number, a phone that is not linked SHALL get a fixed explanation of how to link, at most once an hour, without a model call, transcription, download or stored message.

A code that is wrong or expired SHALL be answered as such, within the limit on wrong codes.

#### Scenario: Expired code
- **WHEN** an unknown phone that already got the explanation sends an expired code
- **THEN** it is told that the code is not valid

#### Scenario: Stranger
- **WHEN** an unknown phone sends a voice note
- **THEN** it gets the fixed text and nothing is transcribed

### Requirement: Owner messages come from the manager number
For a linked account, alerts, reminders, background reports, email-reply notices and website-chat forwards SHALL come from the manager number, except for an assistant with its own linked phone. Outside the 24-hour window they SHALL use an approved template if there is one, and otherwise wait.

#### Scenario: Alert for the assistant not chosen
- **WHEN** a customer of assistant B needs help while A is chosen, and the owner wrote an hour ago
- **THEN** the alert arrives, naming B

### Requirement: The manager's chat is not a customer conversation
Manager threads SHALL NOT appear in the inbox, metrics, contacts, campaigns or public API, and customers SHALL never reach the manager.

#### Scenario: Metrics
- **WHEN** the owner sends 20 messages to the manager
- **THEN** the assistant's customer counts are unchanged
