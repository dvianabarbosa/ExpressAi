# Design

## Context

See proposal.md for why; specs for the required behaviour. This change starts after
`assistant-connects-google` is archived and assumes its design (combined `GOOGLE` connect target,
one token set written to the `GOOGLE_CALENDAR` and `GMAIL` rows, granted scopes read from the
token response, `CONNECT_GOOGLE` card, `tools:` context line).

- `MailReaderGateway` is already provider-agnostic in shape (opaque refs and watermarks; its
  Javadoc anticipates "a Gmail API adapter would pack a message id and a historyId"), but every
  method takes `Integration.ImapCredentials`.
- `BotEmailSender`: send transport = IMAP-enabled `SMTP` row, else `GMAIL`, else `SMTP`;
  read transport = `imapTransportFor` (IMAP-enabled `SMTP` only).
- `GmailMailGateway` sends with `gmail.send`; reply threading headers are "only meaningful for
  SMTP" today.
- `DetectEmailRepliesService` polls each bot with unreplied `owner_sent_emails` through
  `MailReaderGateway.since` and matches `References` / `In-Reply-To` against stored Message-IDs.
- Google rules for `gmail.readonly` (restricted): up to 100 listed test users before verification;
  in "Testing" publishing status refresh tokens expire after 7 days; public use needs
  restricted-scope verification plus a CASA assessment, renewed yearly; Limited Use policy.

## Goals / Non-Goals

**Goals:**
- Gmail reading plugs in behind the existing owner tools (`search_email`, `read_email`,
  `reply_email`) and reply detection, with no new tool names for the model.
- The build ships and pilots before Google's approval; going public is a config flip.

**Non-Goals:**
- No push notifications (Gmail `watch` + Pub/Sub); the one-minute polling stays.
- No new storage of mail content.

## Decisions

### D1. `integrations.granted_scopes`
Migration adds `granted_scopes text null` (space-separated, as Google returns it). The Google
callback writes the full granted set to every Google row it touches. NULL means "the scope this
row type always had" (pre-existing rows), so no backfill. `Integration.hasScope(String)` is the
one check; `canReadGmail()` = `GMAIL` row enabled and has `gmail.readonly`.

### D2. Provider-neutral mailbox access on the reader port
`MailReaderGateway` methods take a sealed `MailboxAccess` (`Imap(ImapCredentials)` |
`GmailApi(String accessToken)`), and a routing adapter delegates to `ImapMailReaderGateway` or a
new `GmailApiMailReaderGateway`. Refs stay opaque: IMAP keeps `uidvalidity:uid`, Gmail uses
`g:<messageId>`; a ref of the wrong kind resolves to empty, as a stale ref does today.
- *Alternative: a second port.* Rejected: every caller (toolkit, reply detector) would branch
  on provider; one port keeps them unchanged apart from building the access value.

### D3. Gmail API reader
- `search`: `users.messages.list` with `q` (the owner agent already passes Gmail syntax,
  per the `search_email` description), `maxResults` ≤ 15, then `messages.get(format=metadata)` for
  `From`, `Subject`, `Message-ID`, `Date`.
- `fetch`: `messages.get(format=full)`, text/plain preferred, else HTML stripped to text,
  truncated at the caller's `maxChars`.
- `since`: watermark is a Gmail `historyId`. A null or expired one (`404` from `history.list`)
  returns no messages and the current `historyId` from `users.getProfile`, matching the port's
  "never a historical re-scan" contract. Otherwise `history.list(historyTypes=messageAdded,
  labelId=INBOX)` and `metadata` gets for `In-Reply-To` / `References`.
- Access tokens through `GoogleAccessTokens` (refresh on expiry, persisted). A `401` after refresh
  or `invalid_grant` raises `MailReadException`, logged with ids and status only.
- Provider error bodies through `LogText.bounded`; no subject, sender or body in any log line.

### D4. Read and send transport choice
`BotEmailSender.readTransportFor(botId)`: IMAP-enabled `SMTP` row first, else `GMAIL` row with
`gmail.readonly`, else none. The send order is unchanged. So reading and sending use the same
mailbox in every combination that phase 1 allows (phase 1 never writes a `GMAIL` row when an
`SMTP` row exists).

### D5. Gmail replies thread, sends carry our Message-ID
`GmailMailGateway` builds the raw RFC 822 message with a platform-generated `Message-ID`
(recorded in `owner_sent_emails` as today), and for replies `In-Reply-To` / `References` from the
original plus the original's Gmail `threadId` on `messages.send`. Gmail keeps a client-supplied
Message-ID, so reply detection matches on the same id it stored.

### D6. Pilot gate and the public switch
- `expressai.google.gmail-read.enabled` (`false` | `pilot` | `all`, default `false`) and
  `expressai.google.gmail-read.pilot-emails` (owner login emails).
- The authorize endpoint adds `gmail.readonly` only when the mode is `all`, or `pilot` and the
  caller's login email is listed. The same list must be entered as Google test users by hand;
  the runbook says so, because the two lists can drift.
- `BotResponse` gains `gmailReadAvailable` (eligibility) and `gmailReadGranted`; the card shows
  "Allow reading your Gmail" when available and not granted. That action calls the authorize
  endpoint with target `GMAIL_READ`, requesting only `gmail.readonly` (phase 1 dropped
  `include_granted_scopes`: Google's union would include scopes granted for other assistants).
  The callback adds what this consent granted to the `GMAIL` row's stored `granted_scopes`, so
  the platform builds the union per row itself.
- Readers do not check the switch: a granted scope keeps working if the mode is turned back to
  `false`, so pilots are not cut off by a config change. Disconnect is the off switch.

### D7. Agent evidence
The `tools:` context line gains `gmail reading allowed|not allowed`. The `search_email` and
`read_email` tool descriptions stop saying "IMAP"; when no read transport exists they return the
existing "connect an inbox" message plus, if eligible, a hint that a Connect Google card can be
offered (`offer_connection(google)` refuses only when nothing is missing, now including reading).

### D8. Limited Use compliance
Gmail content exists only in memory during a turn and in the model request for that turn. Nothing
new is persisted except Message-IDs already kept. Anthropic API data is not used for training by
default; the privacy policy and the Google verification answers say Gmail data is processed by an
AI provider to answer the owner. Per-turn conversation history may contain the assistant's own
summary of an email; that is the owner's thread and follows the existing retention and reset
rules. The CASA assessor's questionnaire is answered from this decision.

## Risks / Trade-offs

- [CASA or verification fails or takes months] → nothing public changes; pilots keep working
  under the 100-user cap; the switch stays at `pilot`.
- [Pilots in "Testing" status lose their refresh token every 7 days] → move the app to "In
  production" during review (unverified-app screen, 100 users), or accept weekly reconnects; the
  card shows Connect again when the token dies, as for any `invalid_grant`.
- [Assistant summaries of emails persist in the owner thread] → named in the privacy policy;
  covered by reset; a stricter rule (no quoting) can follow if the assessor asks.
- [Pilot list and Google test users drift] → runbook step; an unlisted pilot gets Google's
  "access blocked" page, which is visible, not silent.
- [`history.list` gaps after long downtime] → a 404 resets the watermark to now; replies in the
  gap are not alerted. Same accepted staleness as the IMAP UIDVALIDITY reset.

## Migration Plan

1. Migration adds `integrations.granted_scopes`; deploy with mode `false` (no behaviour change).
2. Add `gmail.readonly` to the Google consent screen; list pilot emails as Google test users and
   in `pilot-emails`; set mode `pilot`.
3. Submit restricted-scope verification; run CASA with an approved lab.
4. After approval, set mode `all`. Renew CASA yearly (calendar reminder owned by the operator).
Rollback: mode `false` stops requesting the scope; previous tag ignores the new column.

## Open Questions

- Which CASA lab and tier Google assigns (decided by Google at verification; affects cost, not
  design).
- Whether pilots run under "Testing" (weekly reconnect) or "In production unverified" (warning
  screen): an operator choice at step 2.
