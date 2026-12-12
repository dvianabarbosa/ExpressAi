# Spec Delta

## MODIFIED Requirements

### Requirement: Channel and integration credentials are encrypted at rest
Every credential stored to act on a customer's behalf SHALL be stored encrypted: the Instagram access token, the Google Calendar and Gmail OAuth access and refresh tokens, email account passwords, outbound webhook signing secrets, and the owner's own AI provider keys (Anthropic, OpenAI, Gemini). A credential SHALL be readable only through the backend, which holds the key.

#### Scenario: Instagram connected
- **WHEN** an owner connects Instagram to an assistant and the database row is read directly
- **THEN** the stored token is ciphertext, not the token Instagram issued

#### Scenario: Google connected
- **WHEN** an owner connects Google Calendar or Gmail and the stored integration is read directly
- **THEN** neither the access token nor the refresh token appears in it in plain text

#### Scenario: Token refreshed
- **WHEN** the backend refreshes an Instagram or Google token and saves the new one
- **THEN** the newly saved token is also stored encrypted

#### Scenario: AI provider key saved
- **WHEN** an owner saves an Anthropic, OpenAI or Gemini key and the stored row is read directly
- **THEN** the key is ciphertext, and only its last four characters are stored in plain text
