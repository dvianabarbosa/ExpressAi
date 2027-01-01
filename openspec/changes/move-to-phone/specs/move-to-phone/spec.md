## ADDED Requirements

### Requirement: The assistant page links WhatsApp
The assistant page SHALL offer one button to an account that has a manager number, working confirmation email and no linked phone.

#### Scenario: Starting
- **WHEN** the owner presses the button
- **THEN** one linking code is requested, and the message to send is shown with a link and, on wide screens, a QR code

#### Scenario: Not now
- **WHEN** the owner chooses "Not now"
- **THEN** the panel stays hidden in that browser and linking remains available under Account

### Requirement: Consent comes before the act
The page SHALL state, before the press, that the owner agrees to receive WhatsApp messages from ExpressAi and how to stop them.

#### Scenario: Reading the consent
- **WHEN** the panel is offered
- **THEN** the consent and the way to stop are visible beside the button

### Requirement: The panel never claims an unconfirmed link
The panel SHALL say the phone is linked only after the server reports the phone as linked.

#### Scenario: Message sent but email not confirmed
- **WHEN** the owner has sent the code and has not confirmed by email
- **THEN** the panel still shows the message to send
