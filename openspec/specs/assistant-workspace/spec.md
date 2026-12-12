# assistant-workspace Specification

## Purpose
Defines how the owner dashboard presents an AI assistant as the primary object an owner builds,
with WhatsApp and the other messaging channels as optional, independently connected parts of it.

## Requirements

### Requirement: Assistant-first wording
Owner-facing dashboard copy SHALL call the owner's configured AI an "assistant" (es "asistente", va "assistent") in every supported locale (en, es, va), wherever the dashboard currently says "bot". URLs, API paths and data identifiers are not owner-facing and SHALL stay unchanged.

#### Scenario: Sidebar and list
- **WHEN** an owner opens the dashboard in any supported locale
- **THEN** the sidebar entry and the list page title name the owner's assistants, and no owner-facing label on the list, summary, creation or detail screens uses the word "bot"

#### Scenario: Existing links keep working
- **WHEN** an owner follows a bookmarked `/bots/{id}` or `/bots/{id}/settings` link
- **THEN** the same page opens as before

### Requirement: Creating an assistant needs no channel
The creation form SHALL ask only for a name, an appearance and a description of what the business does. It SHALL NOT require, mention as a prerequisite or warn about any messaging channel. A successful creation SHALL open the new assistant's detail page.

#### Scenario: Create without WhatsApp
- **WHEN** an owner submits a name, picks the sky pet and describes the business
- **THEN** the assistant is created with no channel connected, and the owner lands on its detail page with the test chat available

#### Scenario: Missing description
- **WHEN** an owner submits the creation form with an empty business description
- **THEN** the assistant is not created and the form says the description is required

### Requirement: Channels section
The assistant detail page SHALL show a Channels section listing every channel the assistant can be connected to, each with its own connection state and its own connect or manage action. WhatsApp SHALL be listed first and labelled as the main channel. A channel the assistant's capabilities do not allow SHALL NOT be listed.

#### Scenario: Nothing connected
- **WHEN** an owner opens an assistant with no channel connected
- **THEN** the Channels section shows WhatsApp first, marked as the main channel and not connected, followed by the other allowed channels, and the page shows no error state

### Requirement: Per-channel state replaces the single status
The assistant list, summary and detail header SHALL show connected WhatsApp and Instagram as separate indicators instead of one connected/disconnected status. An assistant with no connected channel SHALL be described neutrally as not on any channel yet.

#### Scenario: WhatsApp and Instagram connected
- **WHEN** an assistant has a connected WhatsApp number and a connected Instagram account
- **THEN** its list row and detail header show a WhatsApp indicator and an Instagram indicator, and no "Connected"/"Disconnected" pill

#### Scenario: No channel
- **WHEN** an assistant has no connected channel
- **THEN** its list row reads as not on any channel yet, styled as neutral information and not as a warning or error

### Requirement: WhatsApp-only guidance lives with WhatsApp
Notices and actions that apply only to WhatsApp SHALL appear only in the WhatsApp channel context. The reply-mode notice (new assistants start in whitelist mode) SHALL appear on the WhatsApp channel card. The announcements entry point SHALL be shown only when the assistant has a WhatsApp number.

#### Scenario: Announcements hidden without WhatsApp
- **WHEN** an assistant has no WhatsApp number
- **THEN** its detail page offers no announcements entry point

#### Scenario: Reply-mode notice on the WhatsApp card
- **WHEN** an owner views the WhatsApp channel card of an assistant still in whitelist mode
- **THEN** the card explains that the assistant only answers whitelisted numbers until reply mode is set to all
