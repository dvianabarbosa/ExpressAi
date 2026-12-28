## ADDED Requirements

### Requirement: Only the operator sees access requests
The system SHALL refuse the access request list and every change to it for anyone who is not a signed-in operator.

#### Scenario: Another account opens the list
- **WHEN** an account that is not an operator asks for the list
- **THEN** the answer is 403 and contains no email

### Requirement: The operator grants access from the dashboard
The page SHALL list each email once, as waiting, approved or already having an account, and SHALL change access only after a second click or a submitted form.

#### Scenario: Approving a request
- **WHEN** the operator approves a waiting email and confirms
- **THEN** that email can create an account, and the page says that nobody was emailed

#### Scenario: Taking back an unused approval
- **WHEN** the operator removes access for an approved email that has no account
- **THEN** that email can no longer create an account
