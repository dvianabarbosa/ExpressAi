# Spec Delta

## Purpose

Defines what an owner's assistant may do with the owner's Gmail through Google: search, read and
reply to mail, detect replies, and how Gmail content is protected, once the owner grants it.

## ADDED Requirements

### Requirement: Reading needs the owner's explicit grant
The assistant SHALL read an owner's Gmail through Google only when the owner granted Gmail read access on Google's screen for that assistant. Sending permission alone SHALL NOT allow reading.

#### Scenario: Send only
- **WHEN** an assistant's Gmail connection was granted sending but not reading, and the owner asks what new emails arrived
- **THEN** the assistant says it cannot read the inbox yet and offers to allow reading

### Requirement: Search and read Gmail
With read access, the assistant SHALL search the owner's Gmail with Gmail search terms and read one message at a time, with the same limits as the existing inbox tools: at most 15 results per search and 4 000 characters of body per message, saying when a body was cut.

#### Scenario: Search by sender
- **WHEN** the owner asks for this week's emails from their accountant
- **THEN** the assistant lists at most 15 matching messages, newest first, with sender, subject and date

### Requirement: Reply in the Gmail conversation
A reply the assistant sends to a Gmail message SHALL be confirmed by the owner like every outgoing email, SHALL go from the connected Gmail account, and SHALL appear in the same Gmail conversation as the original for the owner and the recipient.

#### Scenario: Confirmed reply
- **WHEN** the owner asks to answer a client's email and approves the reply
- **THEN** the reply is sent from their Gmail and shows inside the original conversation in Gmail

### Requirement: One mailbox at a time
When an assistant has both an email account with inbox reading enabled and Gmail read access, the assistant SHALL read and send through the email account. Gmail read access SHALL be used only when no such email account is enabled.

#### Scenario: Both present
- **WHEN** an assistant has an enabled email account with inbox reading and Gmail read access
- **THEN** inbox search and replies go through the email account

### Requirement: Reply alerts work on Gmail
Replies to emails the assistant sent from Gmail SHALL be detected and alerted to the owner as replies are for an email account, without scanning mail received before read access was granted.

#### Scenario: Client answers
- **WHEN** the assistant sent a quote from Gmail and the client replies to it
- **THEN** the owner is alerted about the reply as for an email account

### Requirement: Reading is available to pilots until Google approves
Until the operator turns Gmail reading on for everyone, the platform SHALL request Gmail read access only for owners on the operator's pilot list. For every other owner Connect Google SHALL behave as before this change.

#### Scenario: Owner not on the list
- **WHEN** an owner who is not on the pilot list taps Connect Google while reading is in pilot
- **THEN** Google's screen asks for calendar and Gmail sending only

### Requirement: Gmail content is used only to answer the owner
Gmail message content read through Google SHALL be used only to answer the owner in the turn that asked for it. The platform SHALL NOT store message bodies or subjects, SHALL NOT write them to logs, and SHALL NOT use them to train models. Only message ids needed for reply detection SHALL be kept.

#### Scenario: After the turn
- **WHEN** the assistant read three emails to answer the owner
- **THEN** no subject or body of those emails is stored by the platform or present in its logs

### Requirement: Disconnecting ends reading
Disconnecting Gmail SHALL stop every read of that Gmail immediately, including reply detection.

#### Scenario: Disconnected mid-week
- **WHEN** the owner disconnects Gmail and then asks about new emails
- **THEN** the assistant says it no longer has access and reads nothing
