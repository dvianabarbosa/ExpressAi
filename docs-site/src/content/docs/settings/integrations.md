---
title: Integrations
description: Connect email, inbox reading, Google Calendar, Stripe, WhatsApp admin access and your own software to your assistant.
---

Open your assistant's **Settings**, then **Integrations**. Connections belong to this assistant. Signing into ExpressAi with Google does not automatically grant it permission to send email or use your calendar. Connect accounts you are authorised to use for the business.

## Send email

On the **Email** card, choose one method:

- **Sign in with Google**: select the Gmail account and approve access. This method sends email only; it does not enable inbox reading.
- **Connect with app password**: enter your provider's SMTP host, port, security, username, and app password. Set **From address** if it differs from the username and your provider permits it. **Quick setup** offers presets, but check them against your provider's requirements. Select **Verify & connect** and wait for **Connected**.

Gmail's app-password method requires Google two-step verification. Other providers may restrict password-based access; a preset does not override their policy. If verification fails, check the provider settings and credentials rather than repeatedly submitting the same form.

In [General settings](/settings/general/), save **Notification email** as the destination for business notifications. Configure **Additional allowed recipients** only where needed for customer-triggered emails. Connecting an email account sets the sender, not the notification recipient.

## Read the inbox

Choose **Enable inbox reading** to configure IMAP for the same mailbox. Google-only connections need an app password added first. Enter the IMAP host, port, and security, then **Verify & connect**. An existing app-password connection can enable reading without entering its password again.

When reading is on, the owner assistant can search and read messages on request and detect replies to emails it sent. If Google and app-password methods are both connected, sending and reading use the app-password account while reading is enabled; otherwise Google takes precedence for sending. Check the card's status before testing.

**Turn off inbox reading** stops reading without disconnecting sending. See [owner email and alerts](/owner-assistant/email-and-alerts/) for confirmations, limits, and reply notifications.

## Choose a Google calendar

1. Select **Connect Google Calendar**, choose the Google account, and approve access.
2. Once connected, use **Calendar** to choose the calendar for bookings and availability checks. Only calendars you own or can edit appear.
3. Wait for **Calendar saved**. The selection saves immediately and applies to customer bookings and owner-assistant calendar actions.

Without a specific choice, the account's primary calendar is used. Reauthorisation preserves your choice; disconnecting clears it. Verify the business timezone in General and check a test booking in the selected calendar. See [appointment reminders](/automations/appointment-reminders/) for booking-related reminders.

## Connect Stripe

Select **Connect Stripe**, complete Stripe's authorisation, and confirm **Connected**. This enables new checkout links for [catalog products](/settings/catalog/); it is separate from paying your ExpressAi subscription. Available payment methods depend on the Stripe account and checkout eligibility. Disconnecting stops new payments and checkouts until reconnection.

## Link owner access

If this card is titled **Manage from WhatsApp**, your account has its own contact and one link covers all your bots. The steps below are for linking a single bot.

**WhatsApp admin access** lets you manage this bot from your own phone. The bot needs a connected WhatsApp number, but no email account. Select **Link my phone**, send the code from your personal WhatsApp to the bot within ten minutes, then open the confirmation link, emailed to the address you sign in with, within fifteen minutes. Sending the code alone does not activate access.

Confirm **Linked number** before using the assistant for owner tasks. Each bot must be linked separately. Follow [link your number](/owner-assistant/link-number/) for the complete procedure.

## Connect your own software

**API access** and **Webhooks** are available on every bot. Use them to read customers, orders, appointments and products, send messages and approved templates, relay a website chat to you, or receive signed events in your own system. Start with [API keys](/developers/api-keys/) and [webhooks](/developers/webhooks/).
