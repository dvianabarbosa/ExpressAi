---
title: Receive Customer Activity Alerts
description: Get a WhatsApp digest when customers visit or need your personal attention.
---

**Customer activity alerts** keeps you informed without sending a separate notification for every customer message.

## Before You Start

Link your WhatsApp admin number for this assistant in **Settings**, **Integrations**, **WhatsApp admin access**. Linking needs the assistant's sending email integration and notification email, followed by confirmation through the emailed link. The alert switch alone is not enough.

## Steps

1. Open **Settings**, **Automations**, then **Customer activity alerts**.
2. Check **Enabled**; this feature is on by default.
3. In **What to alert about**, enter `ALL` for customer visits, `NEW_ONLY` for first-time customers, or `HANDOFF_ONLY` for conversations needing a person.
4. Choose **Save Changes**.
5. Have a test customer write to the assistant and check your linked WhatsApp chat for the digest.

## Result And Limits

A new visit means a first message or a return after at least an hour of silence. Ordinary activity waits roughly three minutes before being grouped and the platform checks once a minute, so expect the digest **three to four minutes after the customer's first message** (a customer who writes at 19:17 shows up in your chat at about 19:21). Handoffs are eligible on the next minute check. Muted-contact messages can also appear in the digest, subject to the selected scope.

Outside your own 24-hour WhatsApp window, delivery needs an approved activity-alert template. Otherwise alerts wait until you message the assistant; alerts older than 24 hours expire. This is a digest, not a guaranteed immediate emergency notification.

## Next Steps

Open the [inbox](/conversations/inbox/) to handle a request, then [resume replies](/conversations/pause-and-resume/) when finished.
