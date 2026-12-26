---
title: Link your owner number
description: Activate per-bot WhatsApp admin access with a code and email confirmation.
---

Link your personal WhatsApp number to manage one bot from chat. Linking is separate for every bot and does not grant access to other bots in your account.

## Prepare and link

The bot needs a connected WhatsApp number, and your phone must use a different number.

1. In this bot's **Settings**, open **Integrations** and find **WhatsApp admin access**.
2. Select **Link my phone**.
3. From your personal WhatsApp number, send the code to this bot's WhatsApp number within 10 minutes. On your phone, **Send in WhatsApp** opens the chat with the code ready.
4. Open the confirmation email, sent to the address you sign in with, and confirm through its link within 15 minutes. Sending the code alone does not activate access.

The bot does not need an email account for this. When a phone is linked or unlinked, ExpressAi emails your sign-in address, and also the bot's notification email if it is a different one.

Return to the card and check **Linked number**. Then message the bot from that number and ask for an overview. Do not use the linked owner line to test the customer experience; use a different account.

If the email does not arrive, check spam and the inbox of the address you sign in with. On a self-hosted instance, the operator must set up platform email first. Expired links require a new linking attempt. Never share a code or confirmation link with someone you do not intend to authorize.

## Unlink safely

Choose **Unlink number** to remove that number's admin access to this bot. Actions waiting for approval are declined, reminders are cleared, and the admin AI context is reset. Existing messages are retained; the old owner thread can appear in the dashboard labelled as unlinked. It does not become an announcement recipient merely because access was removed.

Linking a different phone does the same to the previous one.

Read [assistant capabilities](/owner-assistant/capabilities/) and [confirmation rules](/owner-assistant/confirmations-and-commands/) before requesting actions.
