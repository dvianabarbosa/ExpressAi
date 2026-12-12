# dashboard-data-path Specification

## Purpose

Keeps a single path between the owner dashboard and assistant data, so that one set of account
ownership checks protects every read and change an owner makes.

## Requirements

### Requirement: Assistant data is reached only through the backend API
The dashboard SHALL read and change assistant data (assistants, their integrations and email accounts, conversations and messages) only by calling the backend API, which checks that the signed-in account owns the assistant. The web app SHALL NOT read or write that data in any store of its own.

#### Scenario: Owner lists their assistants
- **WHEN** a signed-in owner opens the assistants list
- **THEN** the list comes from the backend API and contains only that account's assistants

#### Scenario: Owner asks for another account's assistant
- **WHEN** a signed-in owner requests the conversations of an assistant that belongs to another account
- **THEN** the request is refused, and no data of that assistant is returned

### Requirement: No backend means no assistant data
When the web app cannot reach the backend, or has no backend configured, requests for assistant data SHALL fail with an error, and SHALL NOT be answered from or written to any other store.

#### Scenario: Backend not configured
- **WHEN** the web app runs without a backend configured and an owner saves an email account
- **THEN** the request fails with an error saying the service is unavailable, and nothing is stored

#### Scenario: Backend down
- **WHEN** the backend is unreachable and an owner opens a conversation
- **THEN** the dashboard shows an error, not data from elsewhere

### Requirement: The web app's own data is limited to sign-in
The web app's database SHALL hold only what sign-in needs: accounts, linked sign-in providers, sessions, verification tokens, the access allowlist and demo requests. It SHALL hold no assistants, integrations, conversations or messages.

#### Scenario: After deployment
- **WHEN** this change is deployed
- **THEN** the web app's database has no tables for assistants, integrations, conversations or messages

### Requirement: Customer messages are received only by the backend
Customer messages from every channel SHALL be received and answered only by the backend. The web app SHALL expose no endpoint that receives channel webhooks or runs an assistant turn.

#### Scenario: Webhook posted to the web app
- **WHEN** a request is posted to a channel webhook path that the router would send to the web app
- **THEN** no message is stored and no assistant answers
