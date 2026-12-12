---
title: Link your owner number
description: Activate per-bot WhatsApp admin access with a code and email confirmation.
---

Link your personal WhatsApp number to manage one bot from chat. Linking is separate for every bot and does not grant access to other bots in your account.

## Prepare and link

1. In this bot's **Settings**, **General**, set the notification email to an inbox you control.
2. In **Integrations**, connect Gmail or an SMTP email account for this same bot. ExpressAi uses that connection to send the confirmation.
3. Find **WhatsApp admin access** and select **Generate link code**.
4. From your personal WhatsApp number, send the code to this bot's WhatsApp number within 10 minutes.
5. Open the confirmation email and complete confirmation through its link within 15 minutes. Sending the code alone does not activate access.

Return to the card and check **Linked number**. Then message the bot from that number and ask for an overview. Do not use the linked owner line to test the customer experience; use a different account.

If the email does not arrive, check spam, the notification address and the bot's email connection. Expired links require a new linking attempt. Never share a code or confirmation link with someone you do not intend to authorize.

## Unlink safely

Choose **Unlink number** to remove that number's admin access to this bot. Pending owner actions and reminders are cleared, and the admin AI context is reset. Existing messages are retained; the old owner thread can appear in the dashboard labelled as unlinked. It does not become an announcement recipient merely because access was removed.

Read [assistant capabilities](/owner-assistant/capabilities/) and [confirmation rules](/owner-assistant/confirmations-and-commands/) before requesting actions.
