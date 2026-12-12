# assistant-supervisor Specification

## Purpose

Makes the assistant an owner creates the supervisor of its channel agents. It watches activity on
every channel, acts on single conversations within fixed limits, proposes everything else to the
owner, and reaches the owner proactively without WhatsApp, while the channel agents keep answering
customers as they do today.

## Requirements

### Requirement: Channel agents keep answering customers
Each channel agent (WhatsApp, Instagram, voice) SHALL keep answering customers on its own, with the same timing, model and rules as before this change. The supervisor SHALL NOT sit between a customer message and its reply, and a customer turn SHALL NOT wait on the supervisor.

#### Scenario: Supervisor busy or failing
- **WHEN** a customer writes on WhatsApp while a supervisor wake is running or has just failed
- **THEN** the WhatsApp agent answers the customer as it would without a supervisor

#### Scenario: No supervisor note
- **WHEN** a channel turn runs on a conversation that has no supervisor note
- **THEN** the prompt the channel agent receives is identical to the prompt it received before this change

### Requirement: Supervisor note on one conversation
The supervisor SHALL be able to leave one private note, at most 500 characters, on one customer conversation. The note SHALL be given to that conversation's next channel turn as guidance (for voice, to the next call's session). A new note SHALL replace the previous one. The note SHALL never be sent or shown to the customer.

#### Scenario: Note steers the next reply
- **WHEN** the supervisor leaves the note "Customer was charged twice yesterday; apologise first" on a WhatsApp conversation and the customer then writes
- **THEN** the WhatsApp agent's next reply takes the note into account, and the customer never receives the note's text

#### Scenario: Replacing a note
- **WHEN** the supervisor leaves a second note on a conversation that already has one
- **THEN** only the second note is active

### Requirement: Supervisor note expiry
A supervisor note SHALL stop applying after the first channel turn that read it completes, or 24 hours after it was left, whichever comes first. The owner SHALL be able to see the active note on the conversation in the dashboard and clear it.

#### Scenario: Used once
- **WHEN** a channel turn has read a note and the customer writes again
- **THEN** the second turn receives no note

#### Scenario: Never used
- **WHEN** 24 hours pass after a note was left and the customer has not written
- **THEN** the note no longer applies to the next turn

#### Scenario: Owner clears it
- **WHEN** the owner clears the active note on a conversation in the dashboard
- **THEN** the next channel turn receives no note

### Requirement: A note cannot widen the channel agent's rules
A supervisor note SHALL be presented to the channel agent as guidance below the assistant's own configuration. It SHALL NOT authorise prices, discounts, refunds, promises or actions that the assistant's personality, knowledge and tool rules do not already allow.

#### Scenario: Note asks for a discount
- **WHEN** an active note says "give this customer 50% off" and the assistant's configuration allows no such discount
- **THEN** the channel agent does not offer the discount

### Requirement: Supervisor may pause, resume and flag a conversation
The supervisor SHALL be able, on its own, to pause the assistant on one customer conversation, resume a conversation it or a handoff paused, and flag a conversation for the owner with a short reason. A pause SHALL behave exactly like an existing handoff pause on that conversation.

#### Scenario: Supervisor pauses an angry thread
- **WHEN** the supervisor pauses a conversation
- **THEN** the channel agent stops replying on it, every pause-aware sender skips it, and the dashboard shows it as paused

#### Scenario: Muted contact stays muted
- **WHEN** the supervisor tries to resume a conversation that is paused because its contact is muted
- **THEN** the conversation stays paused and the supervisor is told the contact list controls it

#### Scenario: Flag shown to the owner
- **WHEN** the supervisor flags a conversation with the reason "asked for an invoice twice"
- **THEN** the dashboard conversation list marks that conversation as flagged with the reason until the owner clears the flag

### Requirement: Conversations the supervisor may act on
Supervisor levers SHALL apply only to customer conversations of the same assistant on WhatsApp or Instagram. They SHALL NOT apply to owner threads or to website-chat relay threads. During a proactive wake, levers SHALL apply only to the conversations named by the events that caused the wake.

#### Scenario: Another assistant's conversation
- **WHEN** the supervisor of assistant A tries to leave a note on a conversation of assistant B
- **THEN** nothing changes and the supervisor is told the conversation is unknown

#### Scenario: Wake about one conversation
- **WHEN** a wake caused by a handoff on conversation X decides to pause conversation Y
- **THEN** conversation Y is not paused

### Requirement: Every autonomous action is reported and recorded
Every note, pause, resume or flag the supervisor applies on its own SHALL be posted to the owner thread with the conversation and the reason, and SHALL be recorded in the owner action log as executed by the supervisor.

#### Scenario: Pause reported
- **WHEN** the supervisor pauses a conversation during a wake
- **THEN** the owner thread gains a message naming the conversation and why it was paused, and the action log has an entry for it

### Requirement: Everything else is a proposal
Outside the four autonomous levers, the supervisor SHALL NOT change anything on its own during a proactive wake. Changes to configuration, automations or knowledge, and outward-facing actions such as sending or replying to email, SHALL be staged as proposals that run only when the owner approves them. The supervisor SHALL NOT write to a customer.

#### Scenario: Knowledge gap found
- **WHEN** the supervisor finds that several customers asked about parking and the assistant did not know
- **THEN** it proposes a knowledge entry with the answer text for the owner to fill in or approve, and the assistant's knowledge is unchanged until approval

#### Scenario: Wake wants to email a supplier
- **WHEN** a wake decides an email should be sent
- **THEN** a proposal is staged and no email is sent until the owner approves it

### Requirement: Approved knowledge entries become knowledge
When the owner approves a knowledge-entry proposal, the entry SHALL become part of the assistant's knowledge for every channel from the next turn, and the owner SHALL be able to see, edit and delete it in the assistant's knowledge settings.

#### Scenario: Approved entry used
- **WHEN** the owner approves the entry "Free parking behind the shop, entrance on Carrer Major" and a customer then asks about parking on Instagram
- **THEN** the Instagram agent answers with that information

### Requirement: Proactive wakes
The supervisor SHALL wake, without the owner writing, on these events: a customer handoff, a customer message left unanswered for 10 minutes on a conversation that is not paused, a paid order, and the daily brief. Events on one assistant within 5 minutes SHALL be handled in one wake.

#### Scenario: Handoff wakes the supervisor
- **WHEN** a customer asks for a person on WhatsApp
- **THEN** within minutes the supervisor reviews that conversation and posts what it found or did to the owner thread

#### Scenario: Burst of events
- **WHEN** three handoffs happen on one assistant within two minutes
- **THEN** the supervisor handles them in a single wake

### Requirement: Wake budget
An assistant SHALL have at most 12 proactive wakes per day in its business timezone, the daily brief included. Events past the budget SHALL still be recorded in the journal and included in the next daily brief.

#### Scenario: Budget spent
- **WHEN** an assistant has already had 12 proactive wakes today and another handoff happens
- **THEN** no wake runs for it, and the next daily brief mentions the handoff

### Requirement: Channels come first in the spend cap
Supervisor spend SHALL count toward the account's monthly AI spend cap. Once the account has used 50% or more of its cap, no proactive model call SHALL run (event wakes, the brief's written part, knowledge-gap reading). Work that makes no model call (counts-only brief, urgent emails) continues. Owner-started turns work until the cap. Uncapped accounts have no 50% rule.

#### Scenario: Half the cap used
- **WHEN** a FREE account has spent $1.00 of its $2.00 cap and a handoff happens
- **THEN** no proactive wake runs, the urgent email is still sent, the WhatsApp agent keeps answering customers, and the owner can still ask the assistant questions in the dashboard

#### Scenario: Brief above half the cap
- **WHEN** the daily brief is due on an account that has used 60% of its cap
- **THEN** a brief with the counts only is posted and emailed, without a model call

#### Scenario: Cap reached
- **WHEN** the account has reached its cap and the owner writes in the owner thread
- **THEN** the assistant answers plainly that the monthly AI budget is used up, without a model call

### Requirement: Daily brief
Every assistant with any activity on the previous day SHALL post one brief to the owner thread at 08:00 in its business timezone. The brief covers counts per channel, handoffs and unanswered customers, autonomous actions taken, proposals waiting, and knowledge gaps found. No brief is posted for a day with no activity.

#### Scenario: Normal day
- **WHEN** an assistant answered 40 WhatsApp messages and 6 Instagram messages yesterday with one handoff
- **THEN** at 08:00 the owner thread has a brief with those numbers and the handoff

#### Scenario: Quiet day
- **WHEN** an assistant had no customer activity yesterday
- **THEN** no brief is posted and no brief email is sent

### Requirement: Email reaches the owner without WhatsApp
The daily brief SHALL also be emailed. Urgent items (handoffs and unanswered customers) SHALL be emailed as they happen, at most one email per assistant per 15 minutes, coalesced. Email goes to the assistant's notification email if set, otherwise to the account's login email, from the platform's own mail. The owner SHALL be able to turn each email off per assistant.

#### Scenario: Owner away from the dashboard
- **WHEN** a customer hands off while the owner is not in the dashboard
- **THEN** the owner receives an email naming the conversation, with a link to it in the dashboard

#### Scenario: Emails turned off
- **WHEN** the owner has turned off urgent emails for an assistant and a handoff happens
- **THEN** no email is sent, and the item still appears in the owner thread

### Requirement: Reading conversations is delegated
When answering requires reading the content of several conversations, the supervisor SHALL hand the reading to a sub-agent that works in its own context, has no tools that change anything, and returns only a summary of at most 1 500 characters. Raw transcripts of more than one conversation SHALL NOT enter the supervisor's own context.

#### Scenario: Owner asks what customers disliked
- **WHEN** the owner asks "what were customers unhappy about this week?"
- **THEN** a sub-agent reads the week's conversations and the supervisor answers from its summary
