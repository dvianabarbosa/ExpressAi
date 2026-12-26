---
title: Email and owner alerts
description: Enable mailbox reading, approve email sends and understand WhatsApp alert timing.
---

The owner assistant uses the email connection on this bot, not a shared ExpressAi inbox. Connect Gmail or SMTP in **Settings**, **Integrations** for sending. For searching and reading mail, enable inbox reading on the **Email** card using the app-password method and the provider's IMAP settings.

## Work with email

Ask for a narrow search, then ask to read or reply to a result. Searches return at most 15 message headers, and message text is limited to 4,000 characters, so a result may not represent a whole long email or attachment.

Email sends and replies both need your [approval](/owner-assistant/confirmations-and-commands/) and share a 20-email-per-day cap for the bot. Owner sends are not restricted by the customer email recipient allowlist; verify recipients yourself. With IMAP reading enabled on the Email account, that account takes precedence over legacy Gmail OAuth for sending, keeping replies in the same mailbox.

## Understand alerts

Replies to emails actually sent by the owner assistant can trigger a WhatsApp alert. This uses email threading information, so it is not a notification for every unrelated message in your inbox.

Customer activity alerts are controlled by the **Owner activity alerts** automation. They combine visits, muted-contact activity and handoffs into a digest rather than notifying on every bubble. Handoffs are eligible on the next minute check; ordinary activity waits at least three minutes. The selected scope can exclude events.

### When to expect the digest

The digest is deliberately not instant. A customer visit is grouped for three minutes so that several customers arriving together produce one message, and the platform checks once a minute, so the digest reaches your admin chat **three to four minutes after the customer's first message**. Example: a customer writes at 19:17, the assistant answers them right away, and your digest arrives at 19:21. A handoff skips the three-minute wait and goes out on the next minute check.

Only a visit counts: the customer's first message ever, or their first message after at least an hour of silence. A customer who keeps chatting within the hour does not trigger another digest. If you check the admin chat before the digest has gone out, ask the assistant "what happened today?" — it reads the same activity and can tell you who wrote even before the digest arrives.

Inside your WhatsApp 24-hour service window, alerts can use ordinary text. Outside it, they need an approved template; otherwise they wait for your next message. Customer-activity alerts expire after 24 hours. A linked admin number is required for these owner WhatsApp notifications.

Review [confirmation rules](/owner-assistant/confirmations-and-commands/) and [owner activity settings](/automations/owner-activity-alerts/).
