# Tasks

Start after `owner-manager-on-whatsapp` is implemented.

## 1. Versions

- [ ] 1.1 Migration and repository for `bot_instruction_versions`, deleted with the assistant; verify a persistence IT for save, newest-first list, trim to 50 and deletion
- [ ] 1.2 Store the replaced text in `UpdateBotSettingsService` before saving the new one, only when it changed; verify tests for a changed text, the same text, a failed version write (text unchanged) and a retry after a failed save (no duplicate version)
- [ ] 1.3 Add list and restore endpoints for the owner; verify controller tests, including 404 for another account

## 2. Proposals

- [ ] 2.1 Add `InstructionEdits`: exact single-match replacement, append, blank and length rules; verify unit tests for no match, two matches, several edits, overlapping edits, and shortening a text over 20,000 characters
- [ ] 2.2 Add the three proposal kinds with base hash and before/after summary; verify `AssistantProposalServiceTest` for approve, stale text and approve twice
- [ ] 2.3 Add `read_assistant_instructions`, `propose_instructions_edit`, `propose_instructions_restore` and `propose_settings_change` with their policy levels, in chat mode only; verify dispatcher tests, refusal in wake and task mode, refused settings, and the locked flavor
- [ ] 2.4 Update the owner prompt: read first, change the existing rule instead of adding a second, ask when unclear, remove "change core bot settings" from the cannot-do list; verify `AnthropicOwnerAdminGatewayTest`

## 3. Preview

- [ ] 3.1 Accept a proposal id in `TestChatUseCase` and answer from an unsaved copy of the assistant; verify tests that nothing is saved, tools stay stubbed, and a decided or foreign proposal is refused
- [ ] 3.2 Add `preview_instructions` for one to three questions; verify tests for the shared rate limit and the spend cap, and that three previews fit the owner turn's time budget

## 4. Dashboard

- [ ] 4.1 Before/after card with "Try it", in en, es and va; verify lint, build and a phone-sized screen
- [ ] 4.2 Test chat on a proposal, with a clear "unapproved text" label; verify locally for a waiting and a decided proposal
- [ ] 4.3 Version list with restore in the assistant's settings; verify locally

## 5. Finish

- [ ] 5.1 Check that no log line contains instruction text; verify a test on the failure paths
- [ ] 5.2 Update `CLAUDE.md` (new tools, versions, test chat on a proposal); verify the note names all of them
- [ ] 5.3 Run all backend module tests, the persistence ITs, and frontend lint and build; verify all green
- [ ] 5.4 After deploy, on an ExpressAi-owned assistant: change, preview, approve and undo from WhatsApp; verify a customer message follows each state
