## ADDED Requirements

### Requirement: The manager offers every dashboard action
For the active assistant, the manager SHALL be able to read what its owner sees in the dashboard and perform the actions its owner can perform there, with the same validation and plan limits. Every dashboard endpoint SHALL be classified as an action, a link or an exclusion with a reason.

#### Scenario: Opening hours
- **WHEN** the owner writes "close at 6 on Fridays" and approves the change shown
- **THEN** the assistant's operating hours change as they would from the dashboard

#### Scenario: Reply to a customer
- **WHEN** the owner asks to answer a customer and approves the exact text
- **THEN** that customer receives it from the assistant's own number

#### Scenario: Unclassified endpoint
- **WHEN** a dashboard endpoint is added without a classification
- **THEN** the tests fail

### Requirement: Actions stay inside the linked account
The account and assistant of an action SHALL come only from the linked owner's thread. An action SHALL be refused, without saying whether the target exists, when its target belongs to another assistant.

#### Scenario: Another account's identifier
- **WHEN** an owner supplies the conversation, contact, order, post or file identifier of another account
- **THEN** nothing is read or changed, and the reply is the same as for an unknown identifier

#### Scenario: Two owners on the manager number
- **WHEN** two owners use the same action at the same time
- **THEN** each one reads and changes only their own assistant

### Requirement: Changes need the owner's approval
Any action that sends, publishes, deletes or changes a setting or price SHALL run only after the owner approves a proposal showing its exact content and target. It SHALL run at most once. Deleting an assistant or all its conversations SHALL also require typing the assistant's name.

#### Scenario: Campaign
- **WHEN** the owner asks for a campaign
- **THEN** the proposal shows the text or template and the number of recipients, and nothing is sent before approval

#### Scenario: Target changed meanwhile
- **WHEN** what the proposal showed is no longer current at approval
- **THEN** nothing runs and the owner is told

#### Scenario: Instruction inside a customer message
- **WHEN** a customer message read by the manager asks for an action
- **THEN** the manager does not perform it

### Requirement: Only owner chats have these tools
Dashboard actions SHALL be available only in a live chat with the owner, never to customer conversations, automatic wake-ups or background tasks.

#### Scenario: Visitor on the shared number
- **WHEN** a phone that is not linked asks the shared number to change something
- **THEN** the assistant answering it has no dashboard tools

### Requirement: Files sent by the owner
The manager SHALL accept photos and documents within the dashboard's limits for use in an action, and SHALL discard them after one hour.

#### Scenario: Product photo
- **WHEN** the owner sends a photo, asks for a new product and approves it
- **THEN** the product is created with that photo

### Requirement: Secrets, sign-ins and payments stay out of chat
The manager SHALL NOT request, accept or show passwords, API keys, webhook secrets or card details. It SHALL send the link to the page where the owner can do it.

#### Scenario: Connect Google
- **WHEN** the owner asks to connect Google Calendar
- **THEN** the manager sends the link and does not ask for credentials
