# Spec Delta

## MODIFIED Requirements

### Requirement: Two chat modes on the assistant page
The assistant page SHALL offer the existing test chat ("Talk to it as a customer") and the owner thread ("Ask about your business") as two modes of one panel. The test chat SHALL keep its behaviour: stateless, every tool stubbed. The page SHALL open on the owner thread when the assistant has no connected channel and its owner thread had no messages before the greeting, and on the test chat otherwise, unless a link asks for a mode.

#### Scenario: Switching modes
- **WHEN** the owner switches from the test chat to "Ask about your business"
- **THEN** the persisted owner thread is shown, and the test chat transcript is untouched when they switch back

#### Scenario: New assistant
- **WHEN** the owner opens an assistant that has no connected channel and has never had an owner-thread message
- **THEN** the page opens on "Ask about your business" with the assistant's greeting shown

#### Scenario: Assistant already in use
- **WHEN** the owner opens an assistant that is connected to WhatsApp
- **THEN** the page opens on the test chat, as before

## ADDED Requirements

### Requirement: The assistant greets a new owner first
When the owner thread of an assistant with no connected channel has no messages, the assistant SHALL post one fixed greeting: who it is, a way to try it as a customer, and a WhatsApp connect card. It SHALL be stored like any assistant message, posted at most once per thread, made with no model call, and SHALL NOT count as unread.

#### Scenario: First visit
- **WHEN** the owner opens a newly created assistant with no channel
- **THEN** the owner thread shows the greeting with a WhatsApp connect card, and the assistant shows no unread item

#### Scenario: Reply to the greeting
- **WHEN** the owner answers the greeting with "yes, let's do it"
- **THEN** the assistant's reply takes the greeting into account and offers the WhatsApp card

#### Scenario: Thread already in use
- **WHEN** the owner opens an assistant with no channel whose owner thread already has messages
- **THEN** no greeting is posted

#### Scenario: After a reset
- **WHEN** the owner resets the owner thread
- **THEN** the greeting stays in the history and is not posted again

#### Scenario: Try as a customer
- **WHEN** the owner chooses to try the assistant as a customer from the greeting
- **THEN** the panel switches to the test chat
