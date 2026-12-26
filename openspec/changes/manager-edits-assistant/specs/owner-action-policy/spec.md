# Spec Delta

## MODIFIED Requirements

### Requirement: Actions that need approval
Sending or replying to email, changing or cancelling a calendar event, changing an automation, adding a knowledge entry, changing or restoring the assistant's instructions, and changing its settings SHALL run only after the owner approves that specific action. The approval request SHALL state exactly what will happen.

#### Scenario: Automation change
- **WHEN** the owner asks the manager to change the daily reminder to 9:00
- **THEN** the manager asks for approval showing the new value, and the automation is unchanged until the owner approves

#### Scenario: Instruction change
- **WHEN** the owner asks the manager to make the assistant more formal
- **THEN** the manager asks for approval showing the changed text, and customers get the old behaviour until the owner approves
