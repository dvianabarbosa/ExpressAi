# Google: sign-in, Calendar and Gmail

One Google OAuth client does three jobs:

- **Sign in with Google** on the sign-in page (optional).
- **Google Calendar**: a bot reads and books appointments on an owner's calendar.
- **Gmail**: a bot sends email from an owner's own Gmail account.

Without a Google client the "Continue with Google" button fails at Google and the Calendar and
Gmail cards are disabled.

## 1. Create the OAuth client

In the [Google Cloud console](https://console.cloud.google.com):

1. Create a project (or pick one) and open **APIs & Services**.
2. Enable the **Google Calendar API** and the **Gmail API**.
3. Configure the **OAuth consent screen**. Give it your app name, your support email, and your
   privacy policy and terms URLs (`PUBLIC_APP_URL/privacy-policy` and `/terms-of-service`; see
   [`configuration.md`](configuration.md) for putting your own identity in them). Add your domain
   as an authorized domain.
4. Add the scopes the app asks for:
   - `https://www.googleapis.com/auth/calendar`
   - `https://www.googleapis.com/auth/gmail.send`
   - plus the basic `openid`, `email` and `profile` for sign-in.
5. Create an **OAuth client ID** of type **Web application**. Under *Authorized redirect URIs* add
   both, with your own `PUBLIC_APP_URL`:

   ```
   https://expressai.example.org/api/auth/callback/google
   https://expressai.example.org/api/google/callback
   ```

   The first is Google sign-in, the second is the Calendar and Gmail connection.

## 2. Configure the instance

Put the same client id and secret in **both** files, then restart:

```sh
# web.env  (sign-in, and the connect flow's redirect)
GOOGLE_CLIENT_ID=...
GOOGLE_CLIENT_SECRET=...

# backend.env  (token exchange and API calls)
GOOGLE_CLIENT_ID=...
GOOGLE_CLIENT_SECRET=...
```

```sh
docker compose up -d
```

## Publishing the consent screen

While the consent screen is in **Testing**, only the test users you list can authorize, and Google
expires their tokens after seven days. For real users switch it to **In production**. The
`calendar` and `gmail.send` scopes are **sensitive scopes**, so Google asks you to verify the app
before the "unverified app" warning goes away: it requires a working privacy policy on a domain you
control, a demonstration video of how each scope is used, and a justification. Plan for that review
before you invite outside users.
