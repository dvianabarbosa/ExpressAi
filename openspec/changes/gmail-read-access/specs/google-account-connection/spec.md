# Spec Delta

## MODIFIED Requirements

### Requirement: One consent connects Calendar and Gmail
A single Connect Google action SHALL ask Google, in one consent screen, for access to the owner's calendar and to send email from their Gmail, and SHALL connect Google Calendar and Gmail for that assistant together. When Gmail reading is available to the owner, the same screen SHALL also ask for permission to read their Gmail; otherwise the platform SHALL NOT ask for it.

#### Scenario: Owner approves everything
- **WHEN** the owner taps Connect Google and approves every permission Google shows
- **THEN** both Google Calendar and Gmail show as connected for that assistant, after one Google screen

#### Scenario: Reading available
- **WHEN** Gmail reading is available to the owner and they approve every permission on Connect Google
- **THEN** the assistant can use their calendar, send from their Gmail and read their Gmail, after one Google screen

## ADDED Requirements

### Requirement: Add Gmail reading to an existing connection
When Gmail reading is available to the owner and their assistant's Gmail connection cannot read, the Google card SHALL offer to allow reading. That action SHALL ask Google only for the missing permission and SHALL keep Calendar and Gmail sending connected whatever the owner answers.

#### Scenario: Owner allows reading later
- **WHEN** an owner connected in phase 1 taps "Allow reading your Gmail" and approves
- **THEN** the assistant can read their Gmail, and Calendar and sending keep working without reconnecting

#### Scenario: Owner declines
- **WHEN** the owner taps "Allow reading your Gmail" and cancels on Google's screen
- **THEN** Calendar and Gmail sending stay connected and reading stays off

### Requirement: The platform knows what Google granted
For every Google connection the platform SHALL record which permissions Google granted, and the card and the assistant SHALL show reading as allowed only when the read permission was granted.

#### Scenario: Assistant asked about reading
- **WHEN** the owner asks the assistant whether it can read their Gmail and only sending was granted
- **THEN** the assistant says it can send but not read, and offers to allow reading
