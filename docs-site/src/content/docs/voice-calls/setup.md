---
title: Set up voice calls
description: Turn on the WhatsApp call button and answer inbound calls with your AI voice assistant.
---

Voice calls let customers call your connected WhatsApp Business number and speak to an AI assistant. Every bot has the **Voice calls** panel; the switch on that panel is the only step. You do not need to contact support or configure anything in Meta.

## Enable and test

1. Open your bot's **Settings**, then **Automations**, then **Voice calls**.
2. Turn on **Answer calls with the AI assistant**.
3. Set **Greeting name**, the name the assistant uses when answering.
4. Select **Save voice settings**.
5. Watch **Call button & voicemail**. ExpressAi first sets up voicemail on your number, then turns on WhatsApp's call button. The status shows **Setting up…** until both are done and **Active since** once they are.
6. Call from another WhatsApp account. Check the introduction, business information and the conversation's call record.

The assistant tells callers they are speaking with AI. It uses the bot's personality, business profile and knowledge, so correct those settings before testing prices, opening hours or delivery information. It ends the call itself once the caller has finished, and hangs up after a long silence on both sides. Supported customer reminders depend on the reminder automation being enabled.

## Turn calls off

Turn off **Answer calls with the AI assistant** and save. The status shows **Turning off the call button…** while ExpressAi removes the call button from your number; customers can no longer start a call once it is gone. Turning the switch back on repeats the setup above.

## Know the limits

Voice calls need a paid plan and your own OpenAI key (add it under **Your AI keys** on the Billing page); the call runs on your key and is billed by OpenAI to your account. Without both, the switch cannot be turned on and says what is missing, and callers hear that you cannot pick up. See [plans and usage](/billing/plans-and-usage/).

Calls are inbound only: the assistant does not call customers or prospects. Live transfer to a human is not implemented. Although the panel contains **Transfer to a human**, a mobile number and availability fields, do not rely on them to connect a live call. A human handoff is a request for follow-up, not a telephone transfer.

Muted contacts are not currently a voice-call blocking list.

Next, check [the call button and voicemail status](/voice-calls/voicemail/) and prepare [voice ordering](/voice-calls/ordering/) if you sell products.
