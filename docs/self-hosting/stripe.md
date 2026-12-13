# Stripe

ExpressAi uses Stripe for two separate purposes. Use **two separate Stripe accounts** for them and
never share keys between the two blocks of settings:

| Purpose | Whose money | Variables |
| --- | --- | --- |
| **Connect**: your owners take payments from *their* customers (orders, deposits) | settles to each owner's own connected Stripe account | `STRIPE_*` |
| **Billing**: owners pay *you* for a plan | your own account | `BILLING_STRIPE_*` |

Both are optional. Without Connect the dashboard hides the customer payment features. Without billing, the billing page shows no upgrade buttons and accounts get the instance default plan (`BUSINESS` by default — unlimited assistants and AI replies; see [`configuration.md`](configuration.md#account-plans-and-limits)).

All addresses below use your own `PUBLIC_APP_URL`, for example `https://expressai.example.org`, and
need the `router` profile ([`quickstart.md`](quickstart.md)) because the webhooks land on the
backend.

## Connect (customer payments)

1. In the Stripe dashboard of the platform account, enable **Connect** and finish the platform
   profile. The code connects owners' Stripe accounts through Stripe's OAuth flow (`read_write` scope).
2. Under **Connect → Settings**, copy the **client ID** (it starts with `ca_`).
3. Add the OAuth **redirect URI**:

   ```
   https://expressai.example.org/api/stripe/connect/callback
   ```

4. Create a **webhook endpoint** that listens to events *on connected accounts*:
   - URL: `https://expressai.example.org/api/webhooks/stripe`
   - Events: `checkout.session.completed` and `account.application.deauthorized`
   - Copy its signing secret.
5. `backend.env`:

   ```sh
   STRIPE_API_KEY=sk_live_...                     # the platform account's secret key
   STRIPE_WEBHOOK_SECRET=whsec_...
   STRIPE_CONNECT_CLIENT_ID=ca_...
   STRIPE_OAUTH_REDIRECT_URL=https://expressai.example.org/api/stripe/connect/callback
   ```

All four must be set for Connect to switch on. Use the test-mode equivalents first
(`sk_test_...`, test client id) and click through a payment.

## Billing (your own plans)

1. In your **billing** Stripe account create two recurring **Products and Prices**, one for each
   paid plan (basic and pro). Copy the two `price_...` ids.
2. Create a webhook endpoint:
   - URL: `https://expressai.example.org/api/webhooks/stripe/billing`
   - Events: `checkout.session.completed`, `customer.subscription.created`,
     `customer.subscription.updated`, `customer.subscription.deleted`
   - Copy its signing secret.
3. `backend.env`:

   ```sh
   BILLING_STRIPE_API_KEY=sk_live_...
   BILLING_STRIPE_WEBHOOK_SECRET=whsec_...
   BILLING_STRIPE_PRICE_BASIC=price_...
   BILLING_STRIPE_PRICE_PRO=price_...
   ```

Billing is on as soon as `BILLING_STRIPE_API_KEY` is set, so set the webhook secret and both prices
in the same restart; otherwise a checkout can complete without the instance learning about it.

## Restart and test

```sh
docker compose up -d
```

Use Stripe's **Send test webhook** on each endpoint and check the delivery result in the Stripe
dashboard and `docker compose logs app`. A signature failure usually means the `whsec_` of the
other endpoint is configured (each endpoint has its own secret).

You are responsible for the tax, invoicing and consumer-law side of whatever you sell.
