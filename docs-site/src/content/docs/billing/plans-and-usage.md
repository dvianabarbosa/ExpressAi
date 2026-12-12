---
title: Plans and usage
description: What each plan includes, how the 14-day trial works, and how to upgrade or manage billing from the dashboard.
---

Open **Billing** in the dashboard sidebar. **Plan & usage** shows your current plan, **Messages this month**, your bot count and the features your plan includes. Limits apply to the whole account, not to each bot separately.

## Plans

Every plan starts with a 14-day free trial: no card, no setup fee, cancel anytime. Annual billing gives two months free.

| Plan | Price | Bots | Monthly messages | Includes |
| --- | --- | --- | --- | --- |
| Basic | EUR 29/month | 1 | 1,000 | AI replies, FAQs and business hours, appointment booking, email support |
| Pro | EUR 79/month | Up to 3 | 5,000 | Everything in Basic, orders and payments (Bizum/Stripe), reminders and surveys |
| Advanced | EUR 199/month | Up to 10 | 20,000 | Everything in Pro, AI voice calls, Instagram DM and API access |
| Enterprise | Custom | Unlimited | Unlimited | Everything in Advanced, dedicated onboarding, custom integrations, SLA and priority support |

There is no free plan. A new account sits on a free tier meant for setting up and testing: one assistant and 100 messages a month, shown as **Gratis** on the Billing page. Move to a paid plan before you hand the number to customers.

Prices exclude VAT. The Stripe checkout shows the final amount and terms before you pay.

## AI allowance and your own AI keys

Every plan, free or paid, includes an AI allowance of **USD 2** each month. It covers the AI work ExpressAi pays for: customer replies on every channel, voice-note transcription, the owner assistant and its background tasks, Instagram Lab generation, website knowledge refreshes and the test chat. The **AI budget this month** bar on the Billing page shows how much is used. Work done with your own AI keys, described below, is not counted.

- At 80%, a notice appears at the top of the dashboard and you receive an email.
- At 100%, you receive a second email and AI pauses until the 1st of next month (Madrid time), unless you have added your own Anthropic key. Each customer who writes while it is paused gets one short message, once per conversation per month, and then no further automatic replies. That message is visible in the conversation and never mentions money or keys.
- While paused, you can still answer customers yourself from the dashboard. Commands, catalog, checkout and referral codes keep working because they do not use AI. The owner assistant and the test chat reply that the allowance is used and point you to the AI keys, and Instagram Lab refuses new AI generations.

### Your AI keys

**Your AI keys**, on the Billing page, lets you add a key from each provider. Once you add one, that provider's work runs on your key and is billed by the provider to your own account, not counted against the allowance.

| Key | What it unlocks |
| --- | --- |
| Anthropic | AI replies to customers, the owner assistant, the test chat, Instagram Lab text and website knowledge, once the free allowance is used |
| OpenAI | Voice notes and voice calls. Voice calls need a paid plan and your own OpenAI key |
| Gemini | AI image designs in Instagram Lab. Template designs keep working without it |

ExpressAi tests a key with the provider before saving it. It is stored encrypted and only its last four characters are ever shown. Use **Replace key** to change it and **Remove** to delete it.

If a provider refuses your key later (revoked, mistyped, or out of credit), ExpressAi never uses its own key as a replacement. The key shows **Not working**, you receive one email and a notice on the dashboard, and that provider's features pause until you replace the key.

Accounts that already had no AI limit before own keys existed keep it for 30 days. The dashboard shows the date from which your own Anthropic key is needed, and you receive an email at the start and one a week before the end.

## Upgrade

The Billing page offers **Upgrade to Básico** (the dashboard's label for Basic) and **Upgrade to Pro**, which open Stripe checkout. After paying, allow a short delay for the plan to refresh; reload if the page still shows the old one.

Advanced and Enterprise are set up with us: write to the operator of your instance (the contact address is on the website) or use **Request a demo** on the website. An account on one of these plans shows **Business** on the Billing page.

Plan features and per-bot capabilities are separate switches. A plan upgrade makes voice calls, API access or Instagram Lab available to your account; each is still enabled on the bot that needs it.

## Manage billing

**Manage billing**, available on Basic and Pro, opens Stripe's customer portal for payment method, invoices and cancellation. Check the effective date shown there. Deleting a bot does not cancel the subscription.

Monthly usage resets at the start of the next calendar month. The per-bot daily message limit, the AI allowance, the Instagram Lab generation counter and the public API daily quota are separate limits. If replies stop, find which counter was reached before upgrading; see [the assistant does not reply](/troubleshooting/not-replying/).

## Costs outside the subscription

Meta charges for WhatsApp template messages (announcements, reminders sent outside the 24-hour window), and bills them directly to your own WhatsApp Business account, not through ExpressAi: add a payment method in WhatsApp Manager so those messages can go out. Replies within 24 hours of a customer's message are free. Stripe charges payment-processing fees on your customers' purchases. Neither is part of the ExpressAi subscription, and both vary by country and message category. Stripe Connect handles your customers' catalog payments; it is not your ExpressAi billing portal.

See [Instagram Lab](/instagram-lab/create-post/) for its separate generation quota.
