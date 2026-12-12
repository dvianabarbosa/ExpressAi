# Proposal

## Why

Owners want their assistant to read and answer their Gmail the way Claude's and ChatGPT's Google
connectors do: one Google consent, no app passwords. Today the assistant reads a mailbox only
through an Email account with an IMAP app password, which most owners do not know how to create.
Reading Gmail through Google needs a *restricted* scope, which Google allows for the public only
after restricted-scope verification and a yearly CASA security assessment. ExpressAi has decided
to commit to that review. This is phase 2; it builds on `assistant-connects-google` (phase 1) and
starts after phase 1 is archived.

## What Changes

- **Read Gmail with one consent.** Connect Google also asks for read access to Gmail
  (`gmail.readonly`) once ExpressAi is approved for it. An assistant already connected to Google
  shows "Allow reading your Gmail" on the same card, which asks only for the extra permission.
- **Before approval, pilots only.** While Google's review is pending, read access is offered
  only to owners on a list the operator controls (Google's test users, at most 100). Everyone else
  sees phase 1 unchanged.
- **The existing email tools read Gmail.** The owner agent's inbox search, read and reply use Gmail
  through Google when read access is granted, and the IMAP Email account otherwise. An Email account
  with IMAP keeps priority, as it does for sending today.
- **Replies are threaded in Gmail.** A reply the assistant sends from Gmail lands in the original
  Gmail conversation, with the right reply headers.
- **Reply alerts work on Gmail.** Detection of replies to emails the assistant sent works for Gmail
  read access as it does for IMAP.
- **The platform remembers what Google granted.** Each Google connection stores the permissions
  Google actually granted, so the card, the agent and the readers know whether reading is allowed.
- **Google's user-data rules are met.** Gmail content is used only to answer the owner in the
  turn that asked for it, never stored beyond the ids already kept for reply detection, never
  logged, and never used to train models; the privacy policy says it is processed by an AI
  provider.

Not in this change: drafts (`gmail.compose`), labels, archiving or deleting mail, Gmail
attachments, customer-facing email as a channel, reading any mailbox other than the connected
Gmail account, MCP.

## Capabilities

### New Capabilities
- `gmail-mailbox-access`: what the assistant may do with an owner's Gmail through Google: which
  permission it needs, how it searches, reads and replies, which mailbox wins when there are two,
  reply detection, the pilot gate before Google's approval, and how Gmail content is handled.

### Modified Capabilities
- `google-account-connection` (created by phase 1): Connect Google requests Gmail read access when
  it is available to the owner, and a connected assistant can add it without reconnecting
  Calendar.

## Impact

- **Backend**:
  - Migration: `integrations.granted_scopes` (text, nullable; NULL = the scope that row type
    always had).
  - `GoogleOAuthClientImpl` / `GoogleOAuthController`: `gmail.readonly` in the requested set when
    the owner is eligible; store granted scopes on every Google row.
  - New Gmail API reader behind `MailReaderGateway` (search, fetch, since by `historyId`);
    the port's credentials parameter becomes a provider-neutral mailbox access type.
  - `BotEmailSender`: picks the read transport (IMAP Email account, then Gmail with read access).
  - `GmailMailGateway`: replies carry `In-Reply-To` / `References` and the Gmail `threadId`;
    sends set their own `Message-ID` so `owner_sent_emails` keeps working.
  - `DetectEmailRepliesService`: works with either reader.
  - Pilot allowlist and switch: `expressai.google.gmail-read.enabled`,
    `expressai.google.gmail-read.pilot-emails`.
- **Frontend**: the Google card's "Allow reading your Gmail" state and copy (en, es, va); the
  Settings Gmail card shows read access.
- **Google Cloud and legal**: add `gmail.readonly` to the consent screen; restricted-scope
  verification (justification, demo video, privacy policy update); CASA assessment through an
  approved lab, renewed yearly. These gate the public launch, not the build.
- **Cost**: the CASA assessment fee, yearly. Reading mail adds tokens to ordinary metered owner
  turns; no new paid provider.
