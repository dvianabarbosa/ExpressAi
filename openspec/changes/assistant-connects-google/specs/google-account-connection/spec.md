# Spec Delta

## Purpose

Lets an owner connect their Google account to an assistant in one step, so the assistant can use
their Google Calendar and send from their Gmail, from the assistant page, the owner thread or
Settings.

## ADDED Requirements

### Requirement: One consent connects Calendar and Gmail
A single Connect Google action SHALL ask Google, in one consent screen, for access to the owner's calendar and to send email from their Gmail, and SHALL connect Google Calendar and Gmail for that assistant together. The platform SHALL NOT ask Google for permission to read the owner's Gmail in this action.

#### Scenario: Owner approves everything
- **WHEN** the owner taps Connect Google and approves every permission Google shows
- **THEN** both Google Calendar and Gmail show as connected for that assistant, after one Google screen

### Requirement: The owner's account is suggested
The Connect Google action SHALL ask Google to pre-select the Google account matching the email the owner signed in to the dashboard with. The owner SHALL still be able to choose another Google account.

#### Scenario: Different Google account
- **WHEN** the owner chooses a Google account other than the suggested one and approves
- **THEN** the assistant is connected to the account the owner chose

### Requirement: Only granted permissions connect
The platform SHALL connect only the integrations whose permission the owner actually granted on Google's screen, and SHALL tell the owner which ones are connected.

#### Scenario: Owner unticks Gmail
- **WHEN** the owner approves calendar access but unticks sending email on Google's screen
- **THEN** Google Calendar is connected, Gmail is not, and the owner is told only Calendar was connected

#### Scenario: Owner cancels
- **WHEN** the owner cancels on Google's screen
- **THEN** nothing is connected or changed and the owner is back on the page they started from

### Requirement: The owner returns where they started
After Google's screen the owner SHALL land back on the page that started the connection: the assistant page or that assistant's Settings. The return destination SHALL be one of the platform's own pages and SHALL NOT be taken from an address supplied in the request.

#### Scenario: Started from the assistant page
- **WHEN** the owner starts Connect Google from the assistant page and approves
- **THEN** they land back on that assistant's page with Calendar and Gmail shown as connected

### Requirement: Calendar and Gmail are shown as abilities, not channels
The assistant page SHALL show Google Calendar and Gmail in a group of their own, separate from customer channels, each with its live connection state and a Connect action while not connected. They SHALL NOT appear as channels anywhere a channel is listed.

#### Scenario: Channel chips
- **WHEN** an assistant has Google Calendar connected and no customer channel
- **THEN** its channel chips still say it has no channel yet

### Requirement: Existing mailbox keeps sending
When an assistant already sends email through an email account or SMTP server, Connect Google SHALL connect Google Calendar only, and the Gmail entry SHALL show that email already goes out through the existing mailbox.

#### Scenario: Assistant with an email account
- **WHEN** an assistant that sends through an email account is connected to Google
- **THEN** Calendar is connected, Gmail is not, and the email entry names the existing mailbox as the sender

### Requirement: Google connect card in the owner thread
An assistant message in the owner thread SHALL be able to carry a Connect Google card. The card SHALL keep no state of its own: it SHALL show Calendar and Gmail as connected or offer Connect, from their live state, and SHALL never expire.

#### Scenario: Connected from Settings
- **WHEN** the owner connects Google from Settings while an older Connect Google card is in the owner thread
- **THEN** the older card shows Google as connected and offers no action

### Requirement: The assistant knows its Google tools
On every owner turn the assistant SHALL know whether Google Calendar and Gmail are connected for it, and SHALL NOT state that either is connected unless the platform reports it connected.

#### Scenario: Owner says it is done
- **WHEN** the owner writes "I connected Google" but Google Calendar is not connected
- **THEN** the assistant does not confirm it and offers the Connect Google card again

### Requirement: The assistant offers Google when asked
When the owner asks the assistant to use their calendar or Gmail and the needed one is not connected, the assistant SHALL post a Connect Google card. It SHALL NOT post one when everything it would connect is already connected, and it SHALL NOT connect anything itself.

#### Scenario: Book on my calendar
- **WHEN** the owner writes "put this on my calendar" and Google Calendar is not connected
- **THEN** the assistant replies with a Connect Google card and creates no event

### Requirement: Drag the pet onto Google
On the assistant page the owner SHALL be able to drag the pet onto the Google card to start Connect Google, with a mouse or touch. Dropping while Google is fully connected SHALL do nothing. The card's Connect button SHALL remain the tap and keyboard path.

#### Scenario: Drop on Google
- **WHEN** the owner drops the pet on the Google card of an assistant without Google Calendar
- **THEN** the Connect Google flow starts

### Requirement: One Google connection flow
The assistant page card, the owner-thread card, dragging the pet and the Settings integration cards SHALL start the same Google connection flow, with the same permissions requested on one Google screen.

#### Scenario: From Settings
- **WHEN** the owner taps Connect on the Google Calendar card in Settings
- **THEN** the same single Google screen asks for calendar and Gmail sending, and the owner returns to Settings

### Requirement: A working connection is replaced only from its own button
A Google consent SHALL connect a tool that is not connected yet, but SHALL replace an already connected Google Calendar or Gmail only when the owner started the consent from that tool's own button in Settings. When a reconnected Google Calendar can no longer write to the calendar the owner chose, the assistant SHALL fall back to the account's primary calendar.

#### Scenario: Connecting Calendar keeps Gmail
- **WHEN** Gmail already sends from one Google account and the owner connects Calendar from the assistant page, choosing another Google account
- **THEN** Calendar uses the account just chosen and Gmail keeps sending from the original one

#### Scenario: Reconnecting Calendar with another account
- **WHEN** the owner reconnects Google Calendar from Settings with an account that cannot write to the calendar they had chosen
- **THEN** the assistant uses that account's primary calendar instead of the old choice

### Requirement: Move-in line after connecting
After a successful Google connection the assistant SHALL post one fixed line to the owner thread naming what it can now do (use the calendar, send from Gmail, or both), with no model call. A failure to post the line SHALL NOT undo or fail the connection.

#### Scenario: Calendar only granted
- **WHEN** the owner connects Google and grants calendar access only
- **THEN** the owner thread gets one line saying the assistant can now use their calendar, and nothing about Gmail
