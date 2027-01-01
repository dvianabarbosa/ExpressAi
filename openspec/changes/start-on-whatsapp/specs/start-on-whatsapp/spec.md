# Spec: start-on-whatsapp

## ADDED Requirements

### Requirement: A visitor starts with a phone
The landing page SHALL let a visitor without an account have the manager number write to their phone.

#### Scenario: A number is free
- **WHEN** a visitor submits a phone and a number with an approved first message is free
- **THEN** that number sends one message with "Sí, empezar" and "No he sido yo"

#### Scenario: No number is free
- **WHEN** no number can write
- **THEN** the visitor is told we will write, keeps their place in the queue, and the operator gets one email

#### Scenario: The phone is a customer, blocked or already invited
- **WHEN** such a phone is submitted
- **THEN** nothing is sent and the page answers as for any other phone

### Requirement: The mailed code creates the account
The system SHALL create and link an account only when the phone that accepted types the code mailed to the address it gave.

#### Scenario: Right code
- **WHEN** the code is typed from that phone within 15 minutes
- **THEN** the account exists, holds the number and is linked, and setup asks for the business name

#### Scenario: Wrong, expired or another phone's code
- **WHEN** any of these is typed
- **THEN** no account is created and the chat says how to get another code

#### Scenario: The number was taken meanwhile
- **WHEN** another visitor finished first
- **THEN** the account is created and its own number writes as soon as one is free

### Requirement: The website accepts accounts opened in the chat
The website SHALL let an address proven in the chat sign in without an invitation, and SHALL NOT let it register with a password before the mailbox is proven there.

#### Scenario: Opening the website later
- **WHEN** that owner continues with Google, or follows the link from "forgot password"
- **THEN** they reach the same account

#### Scenario: Somebody else registers the address
- **WHEN** it is registered with a password
- **THEN** the website answers as for any address without access
