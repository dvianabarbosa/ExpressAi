# credential-storage Specification

## Purpose

Defines how the credentials an assistant uses to reach its channels and integrations are stored, so
that a copy of the database alone never gives anyone access to a customer's accounts.

## Requirements

### Requirement: Channel and integration credentials are encrypted at rest
Every credential stored to act on a customer's behalf SHALL be stored encrypted: the Instagram access token, the Google Calendar and Gmail OAuth access and refresh tokens, email account passwords, and outbound webhook signing secrets. A credential SHALL be readable only through the backend, which holds the key.

#### Scenario: Instagram connected
- **WHEN** an owner connects Instagram to an assistant and the database row is read directly
- **THEN** the stored token is ciphertext, not the token Instagram issued

#### Scenario: Google connected
- **WHEN** an owner connects Google Calendar or Gmail and the stored integration is read directly
- **THEN** neither the access token nor the refresh token appears in it in plain text

#### Scenario: Token refreshed
- **WHEN** the backend refreshes an Instagram or Google token and saves the new one
- **THEN** the newly saved token is also stored encrypted

### Requirement: Credentials stored before this change are encrypted on upgrade
Credentials already stored in plain text SHALL be encrypted without the owner doing anything, and SHALL keep working: no owner has to reconnect a channel or integration because of this change.

#### Scenario: Existing Instagram connection
- **WHEN** the new version starts on a database where an assistant's Instagram token is stored in plain text
- **THEN** that token is stored encrypted afterwards, and the assistant keeps answering Instagram messages and publishing posts

#### Scenario: Existing Google connection
- **WHEN** the new version starts on a database where an assistant's Google tokens are stored in plain text
- **THEN** those tokens are stored encrypted afterwards, and the assistant keeps checking the calendar and creating events

### Requirement: Credentials are kept only in the backend database
Channel and integration credentials SHALL be stored only in the backend's database. The dashboard's web app SHALL NOT store them, and copies it stored in the past SHALL be deleted.

#### Scenario: Old copies in the web app's database
- **WHEN** this change is deployed
- **THEN** the web app's database holds no channel or integration credentials

### Requirement: Credentials are never shown back
The dashboard and the API SHALL never return a credential that an owner or a provider gave the platform. An owner SHALL see only whether a channel or integration is connected and its non-secret details. A secret the platform issues to the owner (an API key, a webhook signing secret) SHALL be shown once, when it is created or rotated.

#### Scenario: Owner opens the integrations settings
- **WHEN** an owner opens an assistant's settings with Instagram, Google and an email account connected
- **THEN** the responses contain each connection's status and details, and no token or password

#### Scenario: Owner creates a webhook endpoint
- **WHEN** an owner creates a webhook endpoint and later lists their endpoints
- **THEN** the signing secret is in the creation response only, and not in the list
