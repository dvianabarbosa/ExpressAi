# Spec Delta

## Purpose

Defines what the owner's assistant can do with the Google Calendar connected to it: read what is
on it, add to it, and change or cancel events, and which of those need the owner's confirmation.

## ADDED Requirements

### Requirement: The assistant reads the owner's calendar
When Google Calendar is connected, the assistant SHALL be able to list the events of the chosen calendar for a day or a date range the owner asks about, with each event's title and start and end times in the business timezone.

#### Scenario: What do I have tomorrow
- **WHEN** the owner asks "what do I have tomorrow?" and the calendar has two events that day
- **THEN** the assistant answers with both events and their times in the business timezone

#### Scenario: Calendar not connected
- **WHEN** the owner asks about their calendar and Google Calendar is not connected
- **THEN** the assistant says it cannot see the calendar yet and offers the Connect Google card

### Requirement: Reading is bounded
A single calendar read SHALL cover at most 31 days and return at most 50 events, and SHALL say when events were left out.

#### Scenario: Busy month
- **WHEN** the owner asks for the next month and the calendar has 80 events in it
- **THEN** the assistant reports the first 50 and says there are more

### Requirement: Creating an event needs no confirmation
The assistant SHALL keep creating events on the owner's own calendar without asking for confirmation, as it does today.

#### Scenario: Block time
- **WHEN** the owner asks to block Friday 10:00 to 12:00 for inventory
- **THEN** the event is created and the assistant confirms it

### Requirement: Changing or cancelling an event needs the owner's confirmation
Updating or cancelling an existing event SHALL run only after the owner confirms it, the same way as sending an email: an Approve card on the dashboard owner thread, the exact YES reply on a linked WhatsApp thread. Declining, any other WhatsApp reply, or expiry SHALL leave the event unchanged, and what happened SHALL be recorded in the owner action log.

#### Scenario: Cancel approved on the dashboard
- **WHEN** the owner asks to cancel Thursday's dentist appointment and approves the card
- **THEN** the event is cancelled and the action log records that it ran

#### Scenario: Owner declines
- **WHEN** the assistant proposed a calendar change and the owner declines it
- **THEN** the event is unchanged and the action log records that it did not run

#### Scenario: WhatsApp reply other than YES
- **WHEN** the owner on a linked WhatsApp thread answers a staged calendar change with "wait"
- **THEN** the event is unchanged and the action log records that it did not run

### Requirement: The assistant acts only on events it has read
The assistant SHALL update or cancel only an event that a calendar read in the same owner thread returned, and SHALL NOT guess an event's identity from its title alone.

#### Scenario: Unknown event
- **WHEN** the owner asks to move "the meeting with Ana" and no read has returned such an event
- **THEN** the assistant reads the calendar first, and asks which event if more than one matches

### Requirement: Every read and write uses the chosen calendar
Every calendar read and write by the assistant SHALL go to the calendar the owner chose in Settings, or to the account's primary calendar when none was chosen.

#### Scenario: Shop calendar chosen
- **WHEN** the owner has chosen their "Shop" calendar and asks what is on tomorrow
- **THEN** the assistant reads the "Shop" calendar, not the primary one
