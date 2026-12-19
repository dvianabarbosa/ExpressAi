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

## AI allowance

Every account has an AI allowance each month, set by its plan. It covers the AI work ExpressAi pays for: customer replies on every channel, voice-note transcription, voice calls, the owner assistant and its background tasks, Instagram Lab generation, website knowledge refreshes and the test chat. On ExpressAi's hosted service the default is **USD 2** on the free tier, **USD 5** on Basic, **USD 15** on Pro and **USD 40** on Business; whoever runs your instance can set other amounts, and an instance without billing may have no limit at all. The **AI budget this month** bar on the Billing page shows how much is used, and does not appear when your account has no limit.

- At 80%, a notice appears at the top of the dashboard and you receive an email.
- At 100%, you receive a second email and AI pauses until the 1st of next month (Madrid time), or until you move to a plan with a bigger allowance. Each customer who writes while it is paused gets one short message, once per conversation per month, and then no further automatic replies. That message is visible in the conversation and never mentions money.
- While paused, you can still answer customers yourself from the dashboard. Commands, catalog, checkout and referral codes keep working because they do not use AI. The owner assistant and the test chat reply that the allowance is used and point you to the Billing page, and Instagram Lab refuses new AI generations.

You cannot add AI keys of your own: every AI call runs on the instance's keys and counts against the allowance. Voice calls need a paid plan.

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
