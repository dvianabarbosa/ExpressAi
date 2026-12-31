## ADDED Requirements

### Requirement: The admin assistant comes before any other
The system SHALL refuse to create an assistant for an account that has not linked the admin assistant, wherever the instance offers one.

#### Scenario: Not linked
- **WHEN** an owner without the link tries to create an assistant, in the dashboard or through the API
- **THEN** nothing is created and they are told to put the admin assistant on their phone first

#### Scenario: Instance without a manager number
- **WHEN** no manager number is configured
- **THEN** assistants are created as before

### Requirement: The admin assistant asks for the customer number
The admin assistant SHALL ask which number will answer the customers before it creates the assistant, and SHALL refuse a manager number.

#### Scenario: Same phone
- **WHEN** the owner answers "this"
- **THEN** the number of the linked phone is used

#### Scenario: Connection
- **WHEN** the assistant is created
- **THEN** the owner receives a link that opens Meta's connection step for it
- **AND** the assistant stays unconnected until Meta confirms the number
