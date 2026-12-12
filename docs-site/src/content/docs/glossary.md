---
title: Glossary
description: Common ExpressAi terms for conversations, payments, channels and integrations.
---

## Assistants and conversations

- **Bot / assistant**: one business assistant with its own settings, channels, knowledge and integrations.
- **Owner assistant**: the admin chat available to the personal WhatsApp number linked to one bot. It is not the customer assistant.
- **Conversation / thread**: messages exchanged with one contact on one channel (WhatsApp, Instagram or website chat). Threads on different channels do not share customer memory.
- **Owner memory**: facts the owner assistant saved about you, on your owner thread. Reset and unlinking clear them.
- **Customer memory**: saved facts about that thread's customer. Resetting memory clears them; marking an order delivered keeps them.
- **Paused**: incoming messages can be recorded while automatic replies are stopped.
- **Muted contact**: a directory entry that silences WhatsApp automation for that number, even before the first message. It is not a voice-call block.
- **Handoff**: asking a person to take over or follow up, not a live telephone transfer.

## Channels and commerce

- **Service window**: WhatsApp's 24 hours after a customer's inbound message during which free-form replies are permitted.
- **Template**: a Meta-approved WhatsApp message format; in Instagram Lab, a visual layout. These are different features.
- **Web chat**: a website visitor relayed to you through the API; answered by a person, never by the assistant.
- **Call button**: WhatsApp's button for calling your business number; added when you turn on voice calls and removed when you turn them off.
- **Coexistence**: using an eligible WhatsApp Business phone app number alongside the API connection.
- **Catalog / retailer ID**: Meta's product collection and the stable identifier for one product.
- **Checkout**: the Stripe payment page for an order. A created checkout is not a confirmed payment or a delivered order.
- **Stripe Connect**: the connection for collecting customer payments, separate from your ExpressAi subscription.

## Integrations

- **Capability**: a feature enabled for a bot; not every capability follows automatically from its subscription plan.
- **AI budget**: the free plan's monthly allowance for AI work (USD 2); when it is used up, AI pauses until the 1st.
- **API key**: a secret authorizing public API requests for one bot.
- **Webhook**: a signed event ExpressAi sends to your HTTPS receiver.
- **Timezone**: the business clock used to interpret schedules; some features have their own override.

Continue with [owner assistant capabilities](/owner-assistant/capabilities/) or the [REST API reference](/developers/rest-api/).
