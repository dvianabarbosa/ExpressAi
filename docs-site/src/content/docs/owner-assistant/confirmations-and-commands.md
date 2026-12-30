---
title: Confirmations and commands
description: Approve or decline what the assistant proposes, and use the owner chat commands.
---

Some actions run only after you approve them: sending or replying to email, changing or cancelling a calendar event, changing an automation, adding something to the assistant's knowledge, and changing or restoring its instructions or settings. The rule is the same in WhatsApp and in the dashboard, and you cannot switch it off by asking.

A background task never sends anything on its own: it reports drafts and findings when it writes back, and sending still goes through this same approval.

## Approve or decline

The assistant shows exactly what will happen, with two buttons: **Approve** and **Decline**. Each pair belongs to one action, so several can wait at once. An action runs at most once and expires after 7 days.

In WhatsApp you can also type an answer when a single action is waiting and it was shown less than 10 minutes ago: exactly `YES`, `SI` or `SÍ` approves, and exactly `NO` declines. Otherwise the assistant shows the buttons again. Any other message, such as `sí, mándalo`, is treated as a normal message: nothing runs, and the action keeps waiting.

A voice note can ask for something, but it never approves or declines.

Check the result message, not just the proposal. The assistant keeps a record of what ran, what you declined and what expired, even after a chat-memory reset.

To delete the assistant or clear all customer conversations, leave just that proposal pending. Type `/clear <exact assistant name>` in the same chat, replacing the placeholder with the name shown. Then tap **Approve** within ten minutes. If a target or audience changes, request a new proposal. If the outcome is unknown, check the dashboard before trying again.

## Owner commands

- `/bot`: resume eligible paused conversations for this bot. It skips contacts paused by the muted-contact list.
- `/bot <number>`: resume that number's conversation and unmute its contact entry. Replace the placeholder with the full number, including country code.
- `/reset`: decline every action waiting in this chat and reset the owner assistant's conversational memory, including saved facts. Messages and the action history remain; this does not undo an email or calendar event.
- `/bots`: choose which assistant you are talking to. Only in the [account contact](/owner-assistant/link-number/).
- `/unlink`: remove this phone's access to your account. Only in the account contact.

These commands require the linked owner number. **Reset chat memory** on **WhatsApp admin access** provides the dashboard reset alternative. New calendar events and reminders for you run without approval; phrase those requests carefully.

See [pause and resume](/conversations/pause-and-resume/) for manual takeover and muted-contact behavior.
