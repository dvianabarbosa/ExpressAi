# Spec Delta

## ADDED Requirements

### Requirement: No AI provider keys are stored for owners
The service SHALL NOT store AI provider API keys (Anthropic, OpenAI, Gemini) on behalf of owners,
encrypted or not. Keys stored before this rule SHALL be deleted on upgrade, and each owner who had
one SHALL get one email telling them to revoke it in the provider's console.

#### Scenario: Upgrade with stored keys
- **WHEN** the new version starts on a database where an owner has a stored Anthropic key
- **THEN** the key no longer exists in the database, and that owner gets one email saying it was removed and should be revoked at Anthropic

#### Scenario: Owner with several keys
- **WHEN** an owner had Anthropic and OpenAI keys stored before the upgrade
- **THEN** both are deleted, and the owner gets one email naming both providers

#### Scenario: Database read directly
- **WHEN** the database is read directly after the upgrade
- **THEN** no table holds an owner's AI provider key in any form
