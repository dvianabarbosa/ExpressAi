## ADDED Requirements

### Requirement: The pet can be dropped on a phone to link WhatsApp
The assistant page SHALL offer the phone to an account that has a manager number, working confirmation email and no linked phone, and SHALL offer a button that does the same as the drop.

#### Scenario: Dropping the pet
- **WHEN** the owner drops the pet on the phone or presses the button
- **THEN** one linking code is requested, and the message to send is shown with a link and, on wide screens, a QR code

#### Scenario: Dropping it elsewhere
- **WHEN** the pet is released outside the phone and every channel card
- **THEN** nothing is requested

#### Scenario: Not now
- **WHEN** the owner chooses "Not now"
- **THEN** the phone stays hidden in that browser and linking remains available under Account

### Requirement: Consent comes before the act
The page SHALL state, before the drop or the press, that the owner agrees to receive WhatsApp messages from ExpressAi and how to stop them.

#### Scenario: Reading the consent
- **WHEN** the phone is offered
- **THEN** the consent and the way to stop are visible beside the button

### Requirement: The preview never claims an unconfirmed link
The preview SHALL show the "I'm here in your phone" greeting only after the server reports the phone as linked.

#### Scenario: Message sent but email not confirmed
- **WHEN** the owner has sent the code and has not confirmed by email
- **THEN** the preview still shows the request to send the message
