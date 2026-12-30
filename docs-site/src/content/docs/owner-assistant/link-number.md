---
title: Link your owner number
description: Manage your assistants from your own WhatsApp, with one contact for the account or a link to each bot.
---

Link your personal WhatsApp number to manage your assistants from chat. There are two ways, and your dashboard shows the one that applies to you:

- **One contact for your account.** ExpressAi gives you a WhatsApp number to write to, and one link covers all your assistants. Open **Account**: if you see **Manage from WhatsApp**, use this way.
- **A link for each bot.** You write to the bot's own number, and each bot is linked separately. Use this way if **Account** sends you to your bots, or while your contact is being prepared.

## Link your account

Your assistants do not need a connected WhatsApp number for this. Use your personal WhatsApp, not a number that one of your assistants answers.

1. In the dashboard, open **Account** and find **Manage from WhatsApp**.
2. Select **Link my phone**.
3. Scan the QR code with your phone, or select **Send in WhatsApp** if you are already on it. Send the message as it is, within 10 minutes.
4. Open the confirmation email, sent to the address you sign in with, and confirm through its link within 15 minutes. Sending the message alone does not activate access.

You can also start from an assistant's page: drag the assistant onto the phone, or select **Move to my phone**, and continue from step 3.

WhatsApp then shows **✅ Phone linked**, and the card shows **Linked number**. Save the number as a contact and ask for an overview by text or voice note.

With several assistants, the chat asks which one you mean. Send `/bots` to switch. A phone can manage only one account. If it was already linked to one of your bots, that link moves to your account.

Anyone with that phone can read your customers' conversations.

## Link a single bot

The bot needs a connected WhatsApp number, and your phone must use a different number.

1. In this bot's **Settings**, open **Integrations** and find **WhatsApp admin access**.
2. Select **Link my phone**.
3. From your personal WhatsApp number, send the code to this bot's WhatsApp number within 10 minutes. On your phone, **Send in WhatsApp** opens the chat with the code ready.
4. Open the confirmation email, sent to the address you sign in with, and confirm through its link within 15 minutes. Sending the code alone does not activate access.

The bot does not need an email account for this. When a phone is linked or unlinked, ExpressAi emails your sign-in address, and also the bot's notification email if it is a different one.

Return to the card and check **Linked number**. Then message the bot from that number and ask for an overview. Do not use the linked owner line to test the customer experience; use a different account.

## If something fails

- **"Something went wrong" on WhatsApp admin access.** Reload the page. If your account has just received its own contact, bots can no longer be linked one by one: open **Account** and link your phone there.
- **The code is invalid or has expired.** Get a new one in the dashboard and send it without changing the message.
- **The chat only answers that you should link your phone.** You are writing from a phone that is not linked, or you have not opened the confirmation email yet.

If the email does not arrive, check spam and the inbox of the address you sign in with. On a self-hosted instance, the operator must set up platform email first. Expired links require a new linking attempt. Never share a code or confirmation link with someone you do not intend to authorize.

## Unlink safely

Choose **Unlink number** to remove that number's admin access to this bot. Actions waiting for approval are declined, reminders are cleared, and the admin AI context is reset. Existing messages are retained; the old owner thread can appear in the dashboard labelled as unlinked. It does not become an announcement recipient merely because access was removed.

For the account contact, select **Unlink** in **Account** or send `/unlink` in the chat. The same happens in all your assistants.

Linking a different phone does the same to the previous one.

Read [assistant capabilities](/owner-assistant/capabilities/) and [confirmation rules](/owner-assistant/confirmations-and-commands/) before requesting actions.
