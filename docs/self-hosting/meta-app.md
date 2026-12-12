# The Meta app: WhatsApp and Instagram

WhatsApp and Instagram both run through **one Meta app** that you create and own at
<https://developers.facebook.com>. Nothing in ExpressAi is tied to anyone else's app. This page is
the order of work and the settings the code expects; Meta's own documentation is the authority on
Meta's side, and its screens change often.

Everything below needs the instance reachable on a public `https` address (`PUBLIC_APP_URL`) with
the `router` profile running, because Meta calls the webhook addresses on the backend. See
[`quickstart.md`](quickstart.md).

## What you need first

- A **Meta Business portfolio** (business.facebook.com) for your organisation.
- **Business verification** of that portfolio. Meta requires it for anything beyond test numbers.
- For connecting **other businesses' WhatsApp numbers** (your users' own numbers, through the
  dashboard's "Connect WhatsApp" button): **Tech Provider** status. It comes from App Review,
  where you request **Advanced access** to `whatsapp_business_messaging` and
  `whatsapp_business_management`, with screen recordings of a message being sent and of a template
  being created. Without Advanced access, Graph calls on a WABA your business does not own fail
  with error 200. Review times vary; plan for weeks.
- Public pages Meta asks for in the app settings: a privacy policy, terms of service and a data
  deletion page. The web app serves them at `/privacy-policy`, `/terms-of-service` and
  `/data-deletion`. Set your operator identity first ([`configuration.md`](configuration.md)) so
  they name you, and have them reviewed.

If you only want to run the bot on a number you own, you can stay on a test or your own WhatsApp
Business Account without Tech Provider status.

## 1. Create the app

In the App Dashboard create an app of type **Business**, attach it to your verified portfolio, and
fill in **Settings → Basic**: app icon, category, **App Domains** (your instance's host), the
privacy policy, terms and data deletion URLs above.

Write down the **App ID** (`META_APP_ID`) and the **App Secret** (`WABA_APP_SECRET`).

## 2. WhatsApp

1. Add the **WhatsApp** product to the app.
2. Create a **system user** in Business settings, give it the app and the WhatsApp account, and
   generate a **never-expiring token** with the `whatsapp_business_messaging` and
   `whatsapp_business_management` permissions. This is `WABA_ACCESS_TOKEN`.
3. Under **WhatsApp → Configuration → Webhook** set:
   - Callback URL: `PUBLIC_APP_URL/api/webhooks/whatsapp`
   - Verify token: any string you choose, the same as `WABA_VERIFY_TOKEN`
   - Subscribe to the **messages** field. For the Connect flow below also subscribe to
     `smb_message_echoes`, `smb_app_state_sync` and `history`.
4. Put the values in `backend.env`:

   ```sh
   WABA_ACCESS_TOKEN=...
   WABA_APP_SECRET=...        # signs every webhook; requests without a valid signature are rejected
   WABA_VERIFY_TOKEN=...
   META_APP_ID=...
   ```

   then `docker compose up -d`. Meta's webhook check (`GET` with `hub.challenge`) succeeds once the
   backend is up with the same verify token.

### The "Connect WhatsApp" button (Embedded Signup and Coexistence)

This lets an owner link the number they already use in the WhatsApp Business app. The app keeps
working on the phone while the bot answers through the Cloud API (Meta calls this *Coexistence*).
It needs Tech Provider status.

1. In the App Dashboard add **Facebook Login for Business** and create a configuration for
   WhatsApp **Embedded Signup** with the Coexistence option.
2. Put its id in `backend.env` as `META_ES_CONFIG_ID`. The backend exchanges the sign-up code with
   `META_APP_ID` and the app secret (`META_APP_SECRET`, which defaults to `WABA_APP_SECRET`).
3. Under the Facebook Login for Business settings, allow your instance's host as a valid OAuth
   redirect and JavaScript SDK domain.
4. `COEXISTENCE_ENABLED` (default `true`) is the kill-switch for the onboarding endpoints.

Meta's limits on Coexistence apply to your owners: the number must already be active in the
WhatsApp Business app, cannot already be on the Cloud API, and the owner must open the app at
least every 13 days. Business-initiated conversations outside the 24-hour window need approved
**message templates**; the backend creates and sends them through the template endpoints.

### Optional: Facebook sign-in

To offer "Continue with Facebook" add the **Facebook Login** product and set the valid OAuth
redirect URI `PUBLIC_APP_URL/api/auth/callback/facebook`. Put the app id and secret in `web.env`
as `FACEBOOK_CLIENT_ID` and `FACEBOOK_CLIENT_SECRET`, and build with
`NEXT_PUBLIC_FACEBOOK_LOGIN=true`.

## 3. Instagram

Instagram messaging and posting use the **Instagram product** of the same Meta app (Instagram API
with Instagram Login). It has its own app id and secret, **not** the Meta app's.

1. Add the **Instagram** product. In its API setup, note the **Instagram app ID** (`IG_APP_ID`) and
   **Instagram app secret** (`IG_APP_SECRET`).
2. Add the redirect URI `PUBLIC_APP_URL/api/instagram/callback`, and set `IG_REDIRECT_URI` to the
   same value.
3. Webhook, in the Instagram API setup:
   - Callback URL: `PUBLIC_APP_URL/api/webhooks/instagram`
   - Verify token: `IG_VERIFY_TOKEN`, which defaults to `WABA_VERIFY_TOKEN`
   - Subscribe to **messages**. Webhook signatures use `IG_APP_SECRET`.
4. The backend asks for these scopes when an owner connects an account:
   `instagram_business_basic`, `instagram_business_manage_messages` and
   `instagram_business_content_publish`.
5. In `backend.env`:

   ```sh
   IG_APP_ID=...
   IG_APP_SECRET=...
   IG_REDIRECT_URI=https://expressai.example.org/api/instagram/callback
   ```

While the app is in development mode only people with a role on it (admins, developers, testers)
can connect. Add your own accounts as **Instagram Testers** in the app roles, and have each accept
the invitation from the Instagram account (Settings → Apps and websites), or connecting and
publishing fail.

### App Review for the public

To let people outside your team connect, Meta must approve the Instagram permissions you use.
`instagram_business_content_publish` (posting from the Instagram Lab) has the strictest review:

- The screencast has to show the **whole flow**: the full Instagram login, the consent screen that
  lists "Create and manage content", the action in your product, and the resulting post visible on
  instagram.com. A walk-through of the dashboard alone was rejected.
- Record it in **English**, with captions that say what each step does.
- The demo account must be an Instagram Tester that accepted the invitation, otherwise publishing
  returns error code 10.
- While a review is open Meta blocks Facebook Login for people without a role on the app.

### The Instagram Lab

The AI post generator additionally needs `INSTAGRAM_LAB_ENABLED=true`, the shared render secret
(set for you by compose), `ANTHROPIC_API_KEY`, `GEMINI_API_KEY` and a web image built with
`WITH_CHROMIUM=1`, which adds the browser that draws the posts. See [`configuration.md`](configuration.md).

## 4. Check it

- `GET /api/instance/features` reports `whatsapp` and `instagram` as true once the variables
  above are set. Both are about configuration only; they do not prove Meta can reach you.
- In Meta's webhook settings use **Test** for the `messages` field: the backend logs the delivery
  (`docker compose logs app`), and a bad signature or verify token shows as a 403.
- Connect a bot in the dashboard and send it a message from another phone.

## Voice calls

Calling uses the same WhatsApp number and app, and also needs a LiveKit project: see
[`voice.md`](voice.md).
