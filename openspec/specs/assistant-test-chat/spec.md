# assistant-test-chat Specification

## Purpose
Lets an owner talk to their assistant from the dashboard as a customer would, before or without
connecting any messaging channel, with no real-world side effects and nothing persisted.

## Requirements

### Requirement: Test chat on the assistant page
The assistant detail page SHALL offer a test chat in which the owner writes as a customer and the assistant replies. It SHALL work whether or not any channel is connected, and whatever the assistant's reply mode, pause state or whitelist. The chat SHALL be clearly labelled as a test.

#### Scenario: Assistant with no channel
- **WHEN** an owner whose assistant has no channel writes "¿Qué horario tenéis?" in the test chat
- **THEN** the assistant answers in the test chat using its personality and knowledge

#### Scenario: Labelled as a test
- **WHEN** the test chat is shown
- **THEN** it states that customers do not see it and that actions in it are not carried out

### Requirement: Same context as a customer turn
A test chat reply SHALL use the same business context a WhatsApp turn uses for a first-time customer: personality, knowledge, website brief, business profile, catalog and menu, enabled features, language and business clock. Per-customer context (memory, purchase history, referral discounts) SHALL be empty. A change SHALL apply from the next message.

#### Scenario: Personality edited
- **WHEN** the owner changes the personality in settings and sends a new test message
- **THEN** the reply follows the updated personality

### Requirement: No real side effects
A test chat turn SHALL NOT create payment links or orders, change stock, pause or hand off a conversation, notify the owner, write customer memory, schedule reminders or bookings, send email or messages on any channel, or write to any external service. When the assistant chooses such an action, the reply SHALL say what would happen instead of claiming it was done.

#### Scenario: Customer asks to pay
- **WHEN** the owner, as a customer, asks to order and pay for a catalog product in the test chat
- **THEN** no payment link or order is created, and the reply says that a payment link would be sent in a real conversation

#### Scenario: Booking requested
- **WHEN** the owner asks to book an appointment in the test chat of an assistant with appointments enabled
- **THEN** no booking or calendar event is created, and the reply says the booking would be made in a real conversation

#### Scenario: Handoff requested
- **WHEN** the owner asks to speak to a person in the test chat
- **THEN** no conversation is paused, no owner alert is produced, and the reply says a person would take over in a real conversation

### Requirement: Nothing persisted
A test chat SHALL NOT create or change conversations, messages, contacts, customer memory or metrics, and SHALL NOT appear in the conversation list, metrics, broadcasts or owner alerts. The transcript SHALL live only in the owner's browser session and SHALL be clearable by the owner.

#### Scenario: Metrics unaffected
- **WHEN** an owner exchanges ten test messages
- **THEN** the assistant's conversation count and weekly metrics are unchanged

#### Scenario: Clear the transcript
- **WHEN** the owner clears the test chat
- **THEN** the transcript is empty and the next message starts with no prior history

### Requirement: Bounded input
The server SHALL use at most the 20 most recent prior messages and SHALL reject a single message longer than 2,000 characters. Each prior message SHALL be capped at 2,000 characters. A request with no message text SHALL be rejected.

#### Scenario: Oversized message
- **WHEN** a test message of 2,500 characters is sent
- **THEN** the request is rejected with a validation error and no model call is made

### Requirement: Owner-only and rate limited
Only the assistant's owner SHALL use its test chat. Each assistant SHALL accept at most 30 test messages per rolling 10 minutes. Requests beyond the limit SHALL be refused without a model call and with a message saying when to retry.

#### Scenario: Another account
- **WHEN** a signed-in user who does not own the assistant sends a test message
- **THEN** the request is refused as not found and no model call is made

#### Scenario: Rate limit
- **WHEN** an owner sends a 31st test message within 10 minutes
- **THEN** the request is refused, the dashboard says to try again shortly, and no model call is made

### Requirement: Metered and capped like customer chat
Every test chat model call SHALL be recorded as spend attributed to the assistant and SHALL count toward the account's monthly AI spend cap. When the cap is reached, the test chat SHALL make no model call and SHALL tell the owner the monthly AI limit is reached.

#### Scenario: Cap reached
- **WHEN** the owner's account has reached its monthly AI spend cap and the owner sends a test message
- **THEN** no model call is made and the test chat shows that the monthly AI limit has been reached

#### Scenario: Spend attributed
- **WHEN** a test message is answered
- **THEN** the admin spend page attributes that call's cost to the assistant, not to "unattributed"
