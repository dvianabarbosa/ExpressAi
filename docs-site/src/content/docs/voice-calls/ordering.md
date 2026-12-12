---
title: Take orders by voice
description: Prepare your catalog and payment connection for orders during WhatsApp calls.
---

The voice assistant can assemble an order from your Meta catalog and send a Stripe checkout link to the caller's WhatsApp conversation. A spoken agreement is not a completed payment.

## Before taking orders

Enable voice calls, attach the correct Meta catalog, check product prices and availability, and connect Stripe in **Settings**, **Integrations**. Keep delivery areas, pickup instructions and order cutoffs accurate in the bot's configuration and knowledge. Ordering is unavailable during an active vacation closure.

## What the caller experiences

1. The assistant discusses available products and quantities.
2. It reads back every item, quantity, total, pickup or delivery choice, delivery address if needed, and service day. If the cutoff has passed, it explains the next service day.
3. It asks for explicit spoken confirmation before creating checkout.
4. The payment link arrives in WhatsApp. The assistant can wait briefly for payment confirmation; it does not collect card details aloud.

If confirmation does not arrive during the call, check the payment status before treating the order as paid. Do not create another checkout merely because the caller has not yet seen a confirmation. If the link could not be delivered or the result is uncertain, the assistant requests human follow-up.

## When a person must help

Allergen or ingredient questions, changes to an existing order, cancellations and refunds require a person. For an address outside the delivery area, the assistant can offer pickup. If the caller refuses payment by link, it requests follow-up rather than inventing another payment method. Handoff does not transfer the live call.

See [catalog setup](/settings/catalog/) and [orders and delivery](/conversations/orders/) for the owner-side checks.
