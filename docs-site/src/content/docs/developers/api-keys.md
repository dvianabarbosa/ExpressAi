---
title: API keys
description: Create and rotate per-bot credentials for the public REST API.
---

Every bot has public API access (the `INTEGRATIONS` capability). An API key identifies exactly one bot; requests do not include a bot ID in the URL. Keys currently have the same public read-and-message access, not configurable read-only scopes.

## Create a key

1. Open **Settings**, **Integrations**, **API access** on the intended bot.
2. Enter a descriptive **Key name**, such as the integration's name, and select **Create key**.
3. Store the revealed key securely. The full value is shown only once.
4. Send it from your server or automation tool on every API request.

```http
Authorization: Bearer xai_REPLACE_WITH_YOUR_KEY
```

Alternatively, send `X-Api-Key` with the same value. Use one authentication method per request; a nonempty Bearer token takes precedence. Dashboard login credentials and webhook signing secrets are not public API keys.

## Keep access safe

Do not embed keys in browser JavaScript, mobile bundles, public repositories or support screenshots. Use a separate key for each integration so it can be revoked independently. The key can read customer data, including saved memory, send messages to this bot's existing conversations and send approved templates to any WhatsApp number from the bot's number.

To rotate, create a replacement, update the integration, test it, then **Revoke** the old key. If a key is exposed, revoke it immediately. Revocation stops subsequent authentication; the old secret cannot be recovered.

Missing, invalid or revoked keys receive `401`. A bot whose capability was removed receives `403`. The default quota is 10,000 requests per key per day; exceeding it returns `429` with `{"error":"rate_limit_exceeded"}`. Avoid tight retry loops.

Continue with the [REST API reference](/developers/rest-api/) or configure [webhooks](/developers/webhooks/) to receive events without polling.
