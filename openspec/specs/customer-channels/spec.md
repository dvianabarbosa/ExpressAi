# customer-channels Specification

## Purpose

States which channels an assistant answers its customers on, and that a channel the platform does
not support leaves no endpoint, no settings and no stored data behind.

## Requirements

### Requirement: Supported customer channels
An assistant SHALL answer customers on WhatsApp, Instagram direct messages, website chat and WhatsApp voice calls only. Every conversation the dashboard lists SHALL belong to one of these channels, or be the owner's own thread with the assistant.

#### Scenario: Owner opens the conversation list
- **WHEN** an owner opens an assistant's conversations
- **THEN** each conversation is a WhatsApp, Instagram or website chat conversation (voice calls appear in the caller's WhatsApp conversation), and none is a FastReply conversation

#### Scenario: Owner looks for channels to connect
- **WHEN** an owner opens an assistant's channels and integrations settings
- **THEN** no FastReply connection card is offered

### Requirement: No endpoint for an unsupported channel
The platform SHALL NOT accept inbound events from FastReply. A request to the former FastReply webhook path SHALL store nothing, run no assistant turn and send nothing.

#### Scenario: Event posted to the former webhook
- **WHEN** anyone posts a signed or unsigned event to `/api/webhooks/fastreply/{botId}`
- **THEN** the response is not found, and no conversation, message or turn is created

### Requirement: No stored data for a removed channel
The platform SHALL hold no FastReply conversations, messages or connection credentials. Activity counts, the supervisor and the public messages API SHALL behave as if FastReply had never been a channel.

#### Scenario: After the upgrade
- **WHEN** this change has been deployed
- **THEN** the database holds no FastReply conversation and no FastReply connection, keys or signing secrets

#### Scenario: Activity counts
- **WHEN** the owner asks the assistant how many messages it answered last month
- **THEN** the count includes only the supported channels and does not fail on missing FastReply data

### Requirement: Supported channels keep working
Removing FastReply SHALL NOT change how the assistant answers on WhatsApp, Instagram, website chat or voice, or how the owner thread, dashboard replies and the public messages API work for those channels.

#### Scenario: Customer writes on Instagram
- **WHEN** a customer sends an Instagram message after the upgrade
- **THEN** the assistant answers it as before

#### Scenario: Owner replies from the dashboard
- **WHEN** the owner replies by hand to a WhatsApp conversation from the dashboard
- **THEN** the reply is delivered on WhatsApp as before
