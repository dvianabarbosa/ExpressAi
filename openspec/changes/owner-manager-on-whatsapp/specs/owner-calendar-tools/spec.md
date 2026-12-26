# Spec Delta

## MODIFIED Requirements

### Requirement: Changing or cancelling an event needs the owner's confirmation
Updating or cancelling an existing event SHALL run only after the owner confirms it, the same way as sending an email: an Approve card on the dashboard owner thread, the Approve button (or a typed YES, as `owner-manager-whatsapp` allows) on a linked WhatsApp thread. Declining, any other WhatsApp message, or expiry SHALL leave the event unchanged, and what happened SHALL be recorded in the owner action log.

#### Scenario: Cancel approved on the dashboard
- **WHEN** the owner asks to cancel Thursday's dentist appointment and approves the card
- **THEN** the event is cancelled and the action log records that it ran

#### Scenario: Owner declines
- **WHEN** the assistant proposed a calendar change and the owner declines it
- **THEN** the event is unchanged and the action log records that it did not run

#### Scenario: WhatsApp reply other than YES
- **WHEN** the owner on a linked WhatsApp thread answers a waiting calendar change with "wait"
- **THEN** the event stays as it was and the change is still waiting, with its buttons working
