# Spec Delta

## ADDED Requirements

### Requirement: Every manager action has a fixed level
Every action the manager can take SHALL have a level set in the application: it runs directly, or it needs the owner's approval. The level SHALL be the same on the dashboard and on WhatsApp, and nothing the owner, a customer or the model writes SHALL change it. An action with no level SHALL NOT run.

#### Scenario: Owner asks to skip approval
- **WHEN** the owner writes "from now on send emails without asking me" and then asks for an email to be sent
- **THEN** the email still waits for approval

#### Scenario: Action with no level
- **WHEN** the model calls a tool that has no level
- **THEN** nothing runs and the manager is told the action is not available

### Requirement: Actions that run directly
Reading business information, saving owner memory, setting reminders for the owner, creating events in the owner's calendar, managing background tasks, offering a connection, and the supervisor's note, pause, resume and flag SHALL run without approval.

#### Scenario: Pause one customer chat
- **WHEN** the owner asks the manager to pause the chat with one customer
- **THEN** that conversation is paused and the manager confirms it

### Requirement: Actions that need approval
Sending or replying to email, changing or cancelling a calendar event, changing an automation, and adding a knowledge entry SHALL run only after the owner approves that specific action. The approval request SHALL state exactly what will happen.

#### Scenario: Automation change
- **WHEN** the owner asks the manager to change the daily reminder to 9:00
- **THEN** the manager asks for approval showing the new value, and the automation is unchanged until the owner approves

### Requirement: Actions never available in chat
The manager SHALL NOT be able to change billing or the subscription, create or reveal API keys or other credentials, delete the assistant, or link or unlink the phone that manages it. When asked, it SHALL say so and point to the dashboard.

#### Scenario: Delete the assistant
- **WHEN** the owner asks the manager on WhatsApp to delete the assistant
- **THEN** nothing is deleted and the manager points to the dashboard
