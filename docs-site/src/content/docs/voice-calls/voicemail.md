---
title: Call button and voicemail
description: Understand the call button and voicemail status, and retry a failed setup.
---

When you turn on voice calls, ExpressAi sets up two things on your WhatsApp number, in this order: voicemail, then the call button customers tap to call you. Both appear under one status.

Voicemail is the fallback when an incoming WhatsApp call is rejected or is not answered within 20 seconds. The caller hears an announcement and can leave a message in the WhatsApp conversation. It is not a live transfer or a separate ExpressAi mailbox.

## Check the status

Open **Settings**, **Automations**, **Voice calls** and find **Call button & voicemail**. **What callers hear** shows the announcement based on your bot's name, language and greeting name.

- **Not set up yet**: no setup has run. Check that a number is connected and save with AI answering enabled.
- **Setting up…**: setup is running; the panel refreshes automatically.
- **Active since**: Meta accepted the announcement and the call button; the date records that setup.
- **Turning off the call button…**: you switched voice calls off and the button is being removed; the panel refreshes automatically.
- **Failed**: read the reason beside the status. It does not retry on its own.

## Retry or change it

Save any greeting-name changes before selecting **Re-apply**. The button is unavailable while setup or turn-off is running, or while the greeting differs from its saved value. If setup fails again, share the error text with support, without account credentials.

Changing the bot's name, language or connected number triggers a new announcement automatically while voice calls are on. Check the status again after those changes and test from another account. If your own OpenAI key is missing or stops working, a new announcement can fail; fix the key under **Your AI keys** on the Billing page, then select **Re-apply**.

Return to [voice setup](/voice-calls/setup/) to check the complete calling flow.
