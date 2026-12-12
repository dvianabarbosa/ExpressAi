# owner-assistant-thread Specification

## Purpose

Gives the owner one persisted conversation with their assistant in the dashboard, independent of
any phone number. In it they ask about the business, receive the assistant's proactive reports,
and approve or decline what it proposes.

## Requirements

### Requirement: One owner thread per assistant
Every assistant SHALL have exactly one owner thread, created the first time the owner opens it. Only the account that owns the assistant SHALL be able to read or write it. It SHALL need no channel and no linked phone.

#### Scenario: Assistant with no channel
- **WHEN** the owner of an assistant with no channel opens "Ask about your business"
- **THEN** the owner thread opens and the owner can write to the assistant

#### Scenario: Another account
- **WHEN** a signed-in user requests the owner thread of an assistant they do not own
- **THEN** the request fails as not found and nothing is revealed

### Requirement: Two chat modes on the assistant page
The assistant page SHALL offer the existing test chat ("Talk to it as a customer") and the owner thread ("Ask about your business") as two modes of one panel. The test chat SHALL keep its behaviour: stateless, every tool stubbed.

#### Scenario: Switching modes
- **WHEN** the owner switches from the test chat to "Ask about your business"
- **THEN** the persisted owner thread is shown, and the test chat transcript is untouched when they switch back

### Requirement: The owner asks about the business
In the owner thread the assistant SHALL answer with the owner tools: business overview, exact activity counts, conversation listing and reading (delegated when several are read), automations, owner memory, reminders for the owner, background tasks, and the mail tools when an email integration exists.

#### Scenario: Message count
- **WHEN** the owner asks "how many messages did we reply to last week?"
- **THEN** the assistant answers with the exact count per channel for that week in the assistant's business timezone

### Requirement: Replies arrive without reloading
A message the owner sends SHALL be stored right away and answered asynchronously. The reply, and any proactive message posted while the thread is open, SHALL appear without a page reload. If the model call fails, the thread SHALL show an honest failure message and keep the owner's message.

#### Scenario: Slow answer
- **WHEN** the owner asks a question that takes 30 seconds to answer
- **THEN** the owner's message shows immediately, a working indicator shows, and the reply appears when ready

#### Scenario: Model unavailable
- **WHEN** the model call for an owner turn fails
- **THEN** the thread shows that the assistant could not answer right now, and the owner's message stays in the thread

### Requirement: Proposals are approved with a button
Every proposal SHALL appear in the owner thread as a card stating exactly what will happen, with Approve and Decline. Nothing in a proposal SHALL run before Approve. A knowledge-entry proposal SHALL let the owner edit its text before approving. Each decision SHALL be recorded in the owner action log.

#### Scenario: Approve an email
- **WHEN** the owner clicks Approve on a proposal to send an email
- **THEN** the email is sent once, the card shows it as done, and the action log records it as executed

#### Scenario: Decline
- **WHEN** the owner clicks Decline on a proposal
- **THEN** nothing runs, the card shows it as declined, and the action log records it as cancelled

#### Scenario: Double click
- **WHEN** Approve is sent twice for the same proposal
- **THEN** the action runs once

### Requirement: Several proposals may wait at once
The owner thread SHALL allow several pending proposals at the same time. A pending proposal SHALL expire after 7 days, and the expiry SHALL be recorded in the owner action log.

#### Scenario: Two proposals
- **WHEN** a wake proposes a knowledge entry and the owner then asks for an email to be drafted
- **THEN** both cards are pending and each can be approved or declined independently

#### Scenario: Expired
- **WHEN** a proposal has been pending for 7 days
- **THEN** its card shows it as expired and Approve no longer runs it

### Requirement: Unread inbox
Messages the assistant posts to the owner thread while the owner is not viewing it SHALL count as unread. The unread count SHALL show on the assistant in the dashboard's assistant list and navigation, and SHALL reset when the owner opens the thread.

#### Scenario: Brief while away
- **WHEN** the daily brief is posted while the owner is not in the dashboard
- **THEN** the assistant shows one unread item the next time the owner signs in

### Requirement: Owner memory in the owner thread
The owner thread SHALL keep the owner memory (facts the assistant saves about the owner, with the existing caps) and use it on every owner turn. When the owner thread is created for an assistant that has a live WhatsApp admin thread, that thread's owner memory SHALL be copied into it once.

#### Scenario: Linked owner opens the dashboard thread
- **WHEN** an owner who already uses WhatsApp admin access opens the owner thread for the first time
- **THEN** the facts their WhatsApp admin thread remembered are present in the owner thread

### Requirement: Resetting the owner thread
The owner SHALL be able to reset the owner thread. A reset SHALL clear the AI context and owner memory, decline every pending proposal, and keep the message history and the owner action log.

#### Scenario: Reset
- **WHEN** the owner resets the owner thread with one proposal pending
- **THEN** the assistant answers the next message without earlier context or memory, the proposal is shown as declined, and the action log still lists everything that ran before

### Requirement: Owner threads are not customer conversations
The owner thread SHALL be excluded from customer conversation lists, customer metrics and activity counts, broadcasts and every other collection send, and the supervisor's levers.

#### Scenario: Weekly metrics
- **WHEN** the owner writes 30 messages in the owner thread during a week
- **THEN** the assistant's customer and message counts for that week do not change

### Requirement: WhatsApp admin access is frozen
Owners who already have a linked WhatsApp admin phone SHALL keep using it as before. For an assistant with no linked admin phone, the dashboard SHALL NOT offer a new WhatsApp admin link and SHALL point to the owner thread instead. Proactive supervisor output SHALL go to the owner thread, not to WhatsApp.

#### Scenario: Assistant never linked
- **WHEN** the owner opens the integrations settings of an assistant with no linked admin phone
- **THEN** no link code can be generated, and the card points to "Ask about your business"

#### Scenario: Assistant already linked
- **WHEN** the owner of an assistant with a live linked admin phone texts it on WhatsApp
- **THEN** the WhatsApp admin agent answers as it did before this change
