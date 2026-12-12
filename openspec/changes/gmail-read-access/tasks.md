# Tasks

## 1. Granted scopes on Google connections

- [ ] 1.1 Migration (next free V number, V131 at time of writing): `integrations.granted_scopes text null`; verify Flyway applies it on a local Postgres and the previous jar still starts against it
- [ ] 1.2 `Integration`: `grantedScopes`, `hasScope(String)` (NULL = the row type's original scope), `canReadGmail()`; map it in the JPA entity; verify domain tests for NULL, send-only and read-granted rows and a persistence IT round-trip
- [ ] 1.3 Google callback stores the full granted set on every Google row it writes; verify a controller test that both rows carry the same set

## 2. Pilot gate and the read consent

- [ ] 2.1 Config `expressai.google.gmail-read.enabled` (`false` | `pilot` | `all`) and `.pilot-emails`; an eligibility check by owner login email; verify unit tests for each mode and an unlisted pilot
- [ ] 2.2 Authorize: add `gmail.readonly` to the combined `GOOGLE` request only when eligible; new target `GMAIL_READ` requesting only `gmail.readonly` (no `include_granted_scopes`), refused when not eligible; verify client and controller tests for eligible, not eligible and `GMAIL_READ`
- [ ] 2.3 Callback for `GMAIL_READ`: add the granted `gmail.readonly` to the `GMAIL` row's stored `granted_scopes`; a cancel keeps Calendar and sending untouched; verify controller tests for approve and cancel
- [ ] 2.4 `BotResponse`: `gmailReadAvailable`, `gmailReadGranted`; verify controller tests for the four combinations

## 3. Gmail API reader behind the existing port

- [ ] 3.1 Change `MailReaderGateway` to take a sealed `MailboxAccess` (`Imap`, `GmailApi`) and route by type; adapt `ImapMailReaderGateway` and every caller with no behaviour change; verify `ImapMailReaderGatewayTest`, toolkit and `DetectEmailRepliesServiceTest` pass unchanged
- [ ] 3.2 `GmailApiMailReaderGateway.search` / `fetch` (`messages.list` with `q`, ≤ 15, metadata headers; full body text/plain else stripped HTML, truncated at `maxChars`; refs `g:<id>`, wrong-kind or missing ref → empty); verify tests against recorded Gmail API JSON, including HTML-only and truncated bodies
- [ ] 3.3 `GmailApiMailReaderGateway.since` on `historyId` (null or 404 → no messages + current id from `getProfile`; otherwise INBOX `messageAdded` with `In-Reply-To` / `References`); verify tests for first run, normal run and expired history id
- [ ] 3.4 Errors: refresh through `GoogleAccessTokens`, `401` after refresh / `invalid_grant` → `MailReadException`; logs carry ids and status only, provider bodies through `LogText.bounded`; verify tests that assert no subject, sender or body appears in captured log output

## 4. Transport choice, replies and reply alerts

- [ ] 4.1 `BotEmailSender.readTransportFor`: IMAP-enabled `SMTP` first, else `GMAIL` with read scope, else none; verify `BotEmailSenderTest` for every combination
- [ ] 4.2 Owner `search_email` / `read_email` use the chosen transport; descriptions no longer say IMAP; with no transport, the reply points to Connect Google when eligible; verify dispatcher tests for IMAP, Gmail and none
- [ ] 4.3 `GmailMailGateway`: raw message with a platform `Message-ID`; replies add `In-Reply-To`, `References` and the original's `threadId`; verify `GmailMailGatewayTest` asserts the raw headers and `threadId`, and that `owner_sent_emails` records the platform Message-ID
- [ ] 4.4 `DetectEmailRepliesService` visits bots whose read transport is Gmail; verify a service test where a Gmail reply to a stored Message-ID produces one owner alert
- [ ] 4.5 Disconnecting Gmail stops reads and reply detection immediately; verify a test that a disconnected row yields no transport and the worker skips the bot

## 5. Agent and dashboard

- [ ] 5.1 `tools:` line gains `gmail reading allowed|not allowed`; `offer_connection(google)` refuses only when nothing is missing, reading included when eligible; verify toolkit and dispatcher tests
- [ ] 5.2 Google card and Settings Gmail card: "Allow reading your Gmail" when available and not granted, reading shown when granted; uses `useGoogleConnect` with the `GMAIL_READ` target; translations en/es/va; verify locally in pilot mode with a listed and an unlisted owner

## 6. Google review, privacy and docs

- [ ] 6.1 Privacy policy: Gmail data is read only to answer the owner, processed by an AI provider, never stored beyond Message-IDs, never used for training or ads (Google Limited Use); verify the policy page in all locales states each point
- [ ] 6.2 Runbook `docs/runbooks/google-oauth-verification.md`: consent-screen scopes, the pilot list kept in sync with Google test users, Testing vs In production during review, verification submission (justification, demo video), CASA lab steps, yearly renewal, the `enabled` switch; verify a second reader can follow it to set pilot mode
- [ ] 6.3 CLAUDE.md note: `granted_scopes`, read transport order, Gmail content never stored or logged, the pilot switch; verify the note names each
- [ ] 6.4 Operator: add `gmail.readonly` to the consent screen, list pilots, set `pilot`; submit restricted-scope verification and book the CASA assessment; verify the submission is acknowledged by Google

## 7. Integration

- [ ] 7.1 Run `mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external` then the module tests, and `npm run lint && npm run build` in `frontend/`; verify all green
- [ ] 7.2 Pilot walk-through on production with a listed Google test user: allow reading from the card, ask the assistant for this week's emails, approve a reply and see it threaded in Gmail, receive the reply alert when the recipient answers
- [ ] 7.3 Confirm an unlisted owner's Connect Google screen asks for calendar and sending only

## Workflow follow-up

- Start apply only after `assistant-connects-google` is archived (this change's `google-account-connection` delta modifies its spec).
- Set `expressai.google.gmail-read.enabled=all` only after Google approves verification and CASA; then archive this change.
- Renew the CASA assessment yearly.
