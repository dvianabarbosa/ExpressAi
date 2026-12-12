---
title: Confirmations and commands
description: Confirm email actions exactly, cancel safely and use the owner chat commands.
---

Email sends and replies are staged for approval rather than sent immediately. There can be only one pending action in an owner thread, and it expires after 10 minutes. A replacement draft supersedes the previous action.

A background task never sends anything on its own: it reports drafts and findings when it writes back, and sending — email or otherwise — still goes through this same confirmed-action flow in chat.

## Confirm or cancel

To execute a live pending action, your next message must contain exactly `YES`, `SI` or `SÍ`. Matching ignores capitalization and surrounding whitespace. Additional words, punctuation or emojis do not count. For example, `sí, mándalo` cancels; Portuguese `SIM` is not accepted.

Anything else cancels the pending action. The assistant reports cancellation and may then answer the new message, but the old draft is not sent. If the action expired, ask for a new draft and approve that one. A YES without a live pending action cannot authorize an old draft.

Check the execution response, not just the earlier proposed email. The assistant keeps evidence of executed, cancelled, replaced and expired actions, even after a chat-memory reset.

## Owner commands

- `/bot`: resume eligible paused conversations for this bot. It skips contacts paused by the muted-contact list.
- `/bot <number>`: resume that number's conversation and unmute its contact entry. Replace the placeholder with the full number, including country code.
- `/reset`: cancel a pending action and reset the owner assistant's conversational memory, including saved facts. Messages and the action history remain; this does not undo an email or calendar event.

These commands require the linked owner number. **Reset chat memory** on **WhatsApp admin access** provides the dashboard reset alternative. Ordinary automation changes, calendar events and owner reminders are not YES-gated; phrase requests carefully.

See [pause and resume](/conversations/pause-and-resume/) for manual takeover and muted-contact behavior.
