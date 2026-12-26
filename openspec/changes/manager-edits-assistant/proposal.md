# Proposal

## Why

"Tell customers we close at 6 on Fridays" is the most natural thing an owner can ask their manager,
and today the manager must answer that it cannot do it. The owner has to open the dashboard, find
the instructions and rewrite them by hand, with no way back if the new text makes answers worse.

## What Changes

- **The manager can edit the assistant's instructions** when the owner asks, on the dashboard or
  WhatsApp. It proposes changes to specific passages, never a silent rewrite. The owner sees before
  and after, and nothing changes until they approve.
- **The owner can try a change first.** On the dashboard, the test chat runs on the proposed text. On
  WhatsApp, the manager shows how the assistant would answer up to three example questions.
- **Every version is kept and can be restored**, whether it was changed by the manager or by hand.
- **The manager can change a few settings** with approval: name, language, timezone and business
  profile.

Not in this change: who the assistant replies to, email addresses and allowlists, WhatsApp account
ids, category and picture; uploaded documents; proposing instruction edits without being asked; and
automatic quality scoring of a change.

## Capabilities

### New Capabilities
- `assistant-instruction-editing`: proposing, previewing, approving and restoring changes to the
  assistant's instructions, and changing basic settings, through the manager.

### Modified Capabilities
- `owner-action-policy`: instruction and settings changes are added to the actions that need approval.
- `assistant-test-chat`: the test chat can run on a proposed, unapproved text.

## Impact

- **Depends on** `owner-manager-on-whatsapp` (action policy, buttons and single approval store).
- **Backend**: new owner tools; three `AssistantProposal.Kind` values; `UpdateBotSettingsService`
  (saves versions); `TestChatService` (draft text); a version repository; the owner prompt.
- **Frontend**: before/after proposal card with "Try it"; version history in the assistant's settings.
- **Database**: one migration, `bot_instruction_versions`.
- **Cost**: previews are ordinary metered test-chat calls, up to three per request.
