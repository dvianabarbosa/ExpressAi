# log-content Specification

## Purpose

Defines what the platform's application logs may say about customers and their accounts, so that
reading the logs never exposes what customers wrote or the credentials that reach their accounts.

## Requirements

### Requirement: Logs never contain customer-written text
Application logs of the backend and the web app SHALL NOT contain the text of customer or owner messages, voice-note transcripts, email bodies, or assistant replies. They MAY name assistants, conversations, messages and events by id, and give counts, statuses, durations and error kinds.

#### Scenario: A customer writes on WhatsApp
- **WHEN** a customer sends a WhatsApp message and the assistant answers it
- **THEN** the logs written for that turn contain ids and outcomes, and neither the customer's text nor the reply

#### Scenario: A turn fails
- **WHEN** an assistant turn fails while answering a customer
- **THEN** the error logged names the conversation and the failure, and does not include the conversation's messages

### Requirement: Logs never contain credentials
Application logs SHALL NOT contain access tokens, refresh tokens, passwords, API keys, signing secrets or one-time codes, whole or in part beyond a short non-secret prefix that identifies which key was used.

#### Scenario: A provider refuses a token
- **WHEN** Instagram, Google or Meta refuses a stored token
- **THEN** the log says which assistant and provider refused it, and does not contain the token

### Requirement: Provider error bodies are bounded
When a call to an outside provider fails, the logged response body SHALL be cut to a bounded length, so that a provider echoing a request back cannot place a whole message or document in the logs.

#### Scenario: Meta answers an error that quotes the request
- **WHEN** a Meta Graph call fails and the error body repeats a long part of what was sent
- **THEN** the log keeps only the start of the body, up to the fixed limit
