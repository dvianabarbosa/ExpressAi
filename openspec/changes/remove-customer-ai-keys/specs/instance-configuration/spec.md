# Spec Delta

## MODIFIED Requirements

### Requirement: Features that need missing credentials are off
A feature that depends on a provider credential the instance has not configured SHALL be unavailable in the dashboard with a plain explanation, and SHALL NOT fail at runtime. This covers Meta WhatsApp and Instagram, Google OAuth, Stripe Connect, LiveKit voice, S3 storage, platform AI keys and platform mail.

#### Scenario: No platform AI keys
- **WHEN** an instance has no platform Anthropic key and an owner opens the test chat
- **THEN** the panel says AI is not configured on this instance and makes no model call. It does not point the owner to any key settings

#### Scenario: No LiveKit configured
- **WHEN** an instance has no voice credentials configured
- **THEN** the voice calls switch is shown disabled with an explanation, and no Meta calling settings are changed
