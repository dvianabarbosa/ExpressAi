# Tasks

## 1. Action policy

- [x] 1.1 Add `OwnerActionPolicy` with the levels in design D2 and remove `GATED_TOOLS`; verify a test that every tool the gateway declares in chat, task and wake mode has a level, and that an unknown tool runs nothing
- [x] 1.2 Stage `configure_automation` through `ProposalDrafts.automationChange`; verify a test that the automation is unchanged before approval and changed once after it
- [x] 1.3 Update the owner prompt: approval for automations, actions never available in chat, no "reply YES" wording; verify `AnthropicOwnerAdminGatewayTest`

## 2. One approval store

- [x] 2.1 Stage WhatsApp actions as `assistant_proposals` on the acting thread; keep wakes on the dashboard thread; verify `OwnerAgentServiceTest` for both surfaces and several pending
- [x] 2.2 Add settling by proposal id for a verified WhatsApp owner to `AssistantProposalUseCase`, checking bot, thread and live link; verify tests for approve, decline, twice, expired, wrong thread and unlinked phone
- [x] 2.3 Make `/reset`, dashboard reset-context and unlink decline the thread's pending proposals; verify `BotAdminLinkServiceTest` and an ingest test for `/reset`
- [x] 2.4 Stop reading and writing `pending_owner_actions`; verify no production caller remains with `grep`

## 3. WhatsApp buttons

- [x] 3.1 Parse `interactive.button_reply` in `WabaWebhookController`; verify a controller test with a recorded payload
- [x] 3.2 Add `WhatsappGateway.sendReplyButtons`, enforcing 3 buttons, 20-character titles and a 1,024-character body; verify a gateway test of the JSON and each limit
- [x] 3.3 Send the buttons from code after the manager's reply, with the full text first when it is long, in en, es and va; decline the proposal if the send fails; verify tests at 1,024 and 1,025 characters and for a failed send
- [x] 3.4 Settle `OWNER_` payloads before every other button branch; verify tests that a Decline tap never changes the marketing opt-out and that a non-owner's tap is dropped without a model call
- [x] 3.5 Implement typed YES and NO (design D6) and exclude voice notes; verify tests for one, several and old pending actions, "sí, envíalo", and a voice note transcribed as "sí"

## 4. Linking

- [x] 4.1 Send the confirmation to the login address over `AccountSecurityNotifier`, add `available()`, and stop using the bot's mailbox for it; verify ingest tests for a bot with no email account, no account found, and a failed send that keeps the code
- [x] 4.2 Send link and unlink alerts to the notification email too when it differs; verify tests for same, different and unset addresses, and one failed send not blocking the other
- [x] 4.3 Remove the `whatsapp_admin_frozen` refusal; refuse a code for relay-only assistants and those with no WhatsApp number, or when platform mail is off; new `LinkStatus` fields; verify `BotAdminLinkServiceTest`
- [x] 4.4 Offer the link flow in `AdminAccessCard`: prerequisites, code with expiry, linked state, different-number note, in en, es and va; verify lint, build and each state locally on a phone-sized screen
- [x] 4.5 Link to the phone option from the dashboard owner thread's header, opening the Integrations tab; verify locally
- [x] 4.6 Run the same teardown when a phone is replaced as when it is unlinked, and send alerts, email-reply notices and website-chat forwards only to the phone linked now; verify tests that fail with the old lookup

## 5. Finish

- [x] 5.1 Update `CLAUDE.md` (owner admin agent, frozen notes, YES gate, action policy); verify no "frozen" text remains
- [x] 5.2 Run all backend module tests, the persistence ITs, and frontend lint and build; verify all green
- [ ] 5.3 After deploy, on an ExpressAi-owned assistant: link a phone, ask by text and voice, approve, decline and unlink; verify the action log matches

## Workflow follow-up

- Archive `assistant-connects-google` before archiving this change: it creates `owner-calendar-tools`.
