# Design

## Context

See proposal.md for why. What shapes the approach:

- The instructions are `bots.personality`, a required text with no length limit. They change only in
  `UpdateBotSettingsService`, which overwrites them and keeps no history. A saved change applies from
  the next customer turn; conversations are not cleared by that service.
- `ProductFlavor.botIdentityLocked()` silently drops instruction and category changes in the HR
  flavor.
- `TestChatService` builds its context from a `Bot`, saves nothing and stubs every tool.
- With `owner-manager-on-whatsapp`, every approval is an `assistant_proposals` row and every tool has
  a level in `OwnerActionPolicy`.

## Goals / Non-Goals

**Goals:**
- The owner approves the exact text that is saved.
- Any change can be undone, including one made by hand.

**Non-Goals:**
- Merging concurrent edits. A stale proposal fails and is proposed again.
- Splitting the instructions into structured sections.

## Decisions

### D1. Edits are exact replacements, applied by code
`propose_instructions_edit(edits: [{old_text, new_text}], append?)`. Each `old_text` must occur exactly
once in the current text. Code builds the result, so passages the model did not name cannot change.
The model reads the text first with `read_assistant_instructions`. An edit that does not match returns
an error the model can correct.
- *Alternative: the model returns the whole new text.* Rejected: it can drop a rule unnoticed, and the
  owner cannot check a long text on a phone.

The result must not be blank. It may not exceed 20,000 characters unless it is shorter than the current
text, so owners with long instructions can still trim them.

### D2. The proposal stores the result and what it was based on
Payload: the edits, the full result, and a SHA-256 of the current text. New kinds: `EDIT_INSTRUCTIONS`,
`RESTORE_INSTRUCTIONS` and `CHANGE_SETTINGS`. On approval, if the current text no longer matches the
hash, the proposal ends as FAILED, nothing is saved, and the owner is told to ask again. The summary
contains only the changed passages, before and after.

### D3. Versions are saved where the text changes
`bot_instruction_versions(id, bot_id, body, source, created_at)`, source `OWNER`, `MANAGER` or
`RESTORE`. `UpdateBotSettingsService` stores the text being replaced whenever the text really changes,
so dashboard edits are covered too. `core-application` has no transactions by design, so order is the
guarantee: the version is written first, then the new text. If the second write fails, the extra version
equals the current text, does no harm, and is reused by the next change instead of stored twice. If the
version cannot be written, the change is not made. The newest 50 per assistant are
kept. Rows are deleted with the assistant. A restore is a new change, so it can also be undone.

### D4. Preview reuses the test chat
`TestChatUseCase.Command` gains an optional proposal id. The service checks that the proposal is pending
and belongs to the assistant, then builds the context from an unsaved copy of the bot with the proposed
text. The browser sends an id, never the text. On WhatsApp the manager calls
`preview_instructions(proposal, questions[1..3])`, which runs the same service. The existing 30 messages
per 10 minutes limit, the spend cap and the tool stubs all apply.

### D4b. One change at a time per bot
`BotChangeLock` runs load, stale check, history and save as one transaction holding the bot's row.
Settings proposals also carry the values shown to the owner and are refused if any of them changed.
Many flows load a bot, call a provider and save it whole. `BotRepository.save` therefore writes the
fields the manager can change only when that copy changed them. A typed YES counts only after the
proposal and its buttons were sent.

### D5. Settings are an allowlist
`propose_settings_change` accepts name, language, timezone and business profile fields only, and calls
`UpdateBotSettingsUseCase`. Anything else is refused by name. Reply mode, allowlists and notification
email are left out because a wrong value can silence the assistant or redirect private email.

### D6. Only the owner can start it
The two proposal tools and the preview are declared in chat mode only, not in wakes or background tasks,
and the dispatcher refuses them elsewhere. A customer's message therefore cannot start an instruction
change while nobody is watching.

## Risks / Trade-offs

- **[Risk] An approved edit makes answers worse.** → Preview before approving; restore in one request.
- **[Risk] Text from a conversation the manager just read ends up in the instructions.** → The owner
  sees the exact passage; customer text is marked as data; there is no path without the owner.
- **[Risk] A contradiction with a rule elsewhere in the text.** → The manager reads the whole text before
  proposing and is told to edit the existing rule instead of appending a second one.
- **[Trade-off] Preview answers are examples, not guarantees.** The copy says so.

## Migration Plan

1. Additive migration for `bot_instruction_versions`; the number is chosen when implementing. No backfill:
   the first change stores the current text.
2. Deploy backend, then frontend.
3. Rollback: redeploy the previous version. The table can stay; proposals of the new kinds must be
   declined before rolling back, because the old code cannot read them.

## Open Questions

- Whether 50 versions is the right number. It is one constant.
