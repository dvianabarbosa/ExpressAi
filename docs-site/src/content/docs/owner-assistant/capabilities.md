---
title: What the owner assistant can do
description: Understand the owner assistant's tools, immediate actions and permission boundaries.
---

The owner assistant answers in the dashboard, under **Ask about your business**, and on the phone you [link to this bot](/owner-assistant/link-number/), by text or voice note. It is separate from the customer assistant and works with this bot's data and connected accounts.

## Ask for help

- Check orders, contacts, notes, documents, surveys, plan usage and Instagram drafts. Renaming a contact takes effect immediately.
- Ask to reply to a customer, change hours or prices, send or schedule a campaign, or publish a post. Check the assistant, text, audience, picture and time before approving. If the full proposal won’t fit, use the dashboard link.
- Send a photo or document on WhatsApp and say what to do with it. Only the latest file is available, for one hour in that chat. Choose the assistant first.
- Get a business overview, metrics and the bot's available automations.
- Read supported automation settings and change them with your approval. Changes still require the relevant feature and valid settings.
- Set a one-time reminder for yourself, even when customer daily reminders are off. If it’s due more than 24 hours after your last WhatsApp message, delivery requires the approved `owner_reminder` template in your assistant’s language. Without it, you’ll get the reminder when you next message the assistant.
- Create a Google Calendar event using the calendar selected for this bot.
- List recent customer conversations and read a thread to understand what happened.
- Read the saved website knowledge, search the web and inspect public pages.
- Search and read email when inbox reading is enabled; draft a new email or a reply for your approval.

When a reply relies on web pages, the assistant's sources are checked automatically. A claim the cited page does not clearly support is listed under **⚠️ Couldn't confirm from the source:** at the end of the reply; check those before acting on them.

Be specific about dates, recipients and which setting to change. Times use the business clock; reminder, order-cutoff or operating-hours timezone overrides can affect that clock. Ask the assistant to state the timezone if a time matters.

## Change how your assistant answers

Ask for the change in your own words: “on Fridays we now close at 6” or “be more formal”. The assistant shows each passage of the instructions before and after, and everything else stays as it is. Your customers get the new text from their next message, after you approve it.

- **Try it first.** In the dashboard, select **Try it** on the proposal and write as a customer. In WhatsApp, ask “how would you answer someone asking about Friday?” to see up to three example answers. Examples are not a guarantee, and they count towards your AI allowance.
- **Undo it.** Ask “undo the last change to the instructions”, or restore a text from **Earlier versions** in [General settings](/settings/general/).
- **Change a few settings.** With your approval it can also change the assistant's name, language, timezone and [business profile](/settings/business-profile/).

If you edit the instructions yourself while a proposal is waiting, your edit wins: approving the old proposal changes nothing, and you can ask for it again.

## It remembers you

The assistant saves facts you tell it — your suppliers, how you like reports, who your accountant is — and uses them later without being asked. Say "remember that…" to save something on purpose, or "forget…" to remove it. To see or edit everything it has saved, open **Conversations**, select your owner thread and use the **Memory** panel, as for [customer memory](/conversations/customer-memory/).

Memory has the same limits as customer memory (up to 20 facts). `/reset`, **Reset chat memory** and unlinking the number clear it. It belongs to the linked owner thread: if you link a different phone, the assistant starts with an empty memory.

## Answer website visitors

If your website's chat widget is connected through the [web chat API](/developers/rest-api/), a visitor who asks for a person reaches you here. Each visitor message arrives as **🌐 Web #CODE · name**, where the code tells visitors apart. To answer, **swipe-reply** to that message in WhatsApp: your reply goes straight to the visitor's chat window and the assistant does not see it. A message you send without quoting a visitor's message goes to the assistant as usual.

Outside WhatsApp's 24-hour window you get one alert per visitor instead, and the held messages arrive when you next write to the bot. Every visitor also appears in **Conversations** with a **Web** badge, so you can answer from the dashboard too.

## Work in the background

For something bigger than one answer — a long supplier search, reading a week of conversations, comparing several websites — the assistant will say it is working on it in the background and write back on the same chat when done. Ask "how is it going?" any time, or tell it to cancel.

## Respect the boundaries

Reading information, scheduling your reminder and creating a calendar event run directly. Emails, automation changes, calendar changes and cancellations, new knowledge, and changes to the instructions or settings wait for your approval. Use the dashboard for sign-ins, linking numbers, billing and creating keys. Never paste passwords or keys into chat. You can approve showing key names or revoking a key. There is a safety ceiling of 200 owner AI turns per day; searches can take longer than ordinary chat.

The assistant cannot use a searched phone number for cold WhatsApp outreach. WhatsApp requires prior opt-in, and Instagram messaging can only reply to conversations the other person started. A public handle is not permission or an API destination for unsolicited DMs.

See [confirmations and commands](/owner-assistant/confirmations-and-commands/) and [email and alerts](/owner-assistant/email-and-alerts/).
