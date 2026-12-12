---
title: The assistant is not replying
description: Diagnose silent replies without deleting conversations or reconnecting unnecessarily.
---

Send one short text from a separate customer account and check whether it appears in **Conversations**. WhatsApp text bursts are combined after a short idle period, so several quick messages may receive one merged reply. Wait for the reply rather than sending repeated tests immediately.

## If the message appears

| Check | What to do |
| --- | --- |
| Paused conversation | A manual reply or takeover may have paused automation. Select **Resume bot** when you are ready to return control. |
| Muted contact | Check **Settings**, **General**, **Contacts**. Unmute intentionally, or use **Unmute and resume** in the conversation. Resume-all skips muted contacts. |
| Reply mode | If **Whitelist** is selected, add the test number with its country code or choose the appropriate broader reply mode. |
| Daily or monthly limit | Check the bot's daily limit and account **Billing** usage. These are separate counters. |
| AI allowance used up, or your AI key stopped working | A dashboard notice and the **AI budget this month** bar on **Billing** show it. Each customer gets one short notice, then silence until the 1st. Answer manually or add or replace your Anthropic key under **Your AI keys**; see [AI allowance](/billing/plans-and-usage/). |
| Vacation or operating hours | Verify dates, hours and timezone. A closure changes what the assistant can offer and can block ordering; it is not always a silent failure. |
| Linked owner number | This number reaches the owner assistant, not the customer flow. Test from another account. |

Do not reset memory as a connection fix: it clears context and saved facts without repairing delivery. Resuming also does not mean every message received while paused will be answered retroactively; send a new test.

## If the message is missing

Check the connected number or Instagram account first. Confirm the customer sent to the intended account, then follow [WhatsApp connection troubleshooting](/troubleshooting/whatsapp-connection/) or [Instagram troubleshooting](/troubleshooting/instagram/).

If it still fails, give support the bot name, channel, test time and timezone, visible status and error text. Exclude passwords, tokens and private customer message contents unless explicitly needed through an appropriate support channel.
