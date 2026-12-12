---
title: Webhooks
description: Receive signed customer and order events and verify deliveries safely.
---

In **Settings**, **Integrations**, **Webhooks**, select **Add endpoint**, enter a public HTTPS URL and choose events. Every bot has webhooks. Store the endpoint's `whsec_...` signing secret when shown; it is separate from your REST API key. Private and local receiver addresses are not supported.

## Events and payloads

| Event | Meaning |
| --- | --- |
| `customer.created` | A new customer conversation is created, including supported imports |
| `customer.updated` | Customer changes such as recorded delivery, phone label or referral assignment |
| `order.created` | Checkout is created |
| `order.paid` | Stripe confirms payment |
| `order.cancelled` | A payment is refunded; not a checkout simply expiring |
| `message.received` | An inbound WhatsApp text, or a tap on a template's quick-reply button. Opt-in: never selected by default |

Customer and order `data` objects use the [REST resource fields](/developers/rest-api/), including customer `memory`. These events are not a complete audit feed for every possible edit.

### `message.received`

Because it carries what customers write, **WhatsApp message received (text or button tap)** is not pre-selected on a new endpoint; tick it yourself. Its `data`:

```json
{"message_id":"wamid.example","from":"+34611222333","text":"Accept","button_payload":"accept:K7QD2M","context_message_id":"wamid.example2","received_at":"2026-10-20T08:01:02Z"}
```

`from` is in E.164 format. A typed message sets `text` and leaves `button_payload` `null`. A quick-reply tap sets `button_payload` to the exact payload you gave when [sending the template](/developers/rest-api/) and `text` to the button's label. `context_message_id` is the message the customer replied to, or `null`. Images, audio, documents, locations, list picks, orders and reactions do not emit this event. There is one event per inbound message, and the envelope `id` stays the same across retries.

```json
{"id":"delivery_example","type":"customer.updated","created_at":"2026-09-09T10:00:00Z","bot_id":"bot_example","data":{"test":true,"message":"ExpressAi webhook test delivery"}}
```

This is the synthetic **Send test** shape: `customer.updated` with test data, not a real customer. Normal deliveries contain the resource object. Treat IDs as opaque.

```http
Content-Type: application/json
X-ExpressAi-Event: customer.updated
X-ExpressAi-Delivery-Id: delivery_example
X-ExpressAi-Timestamp: 1788948000
X-ExpressAi-Signature: sha256=<hex>
```

## Verify before processing

The signature is `sha256=` plus the lowercase hexadecimal HMAC-SHA256 of `timestamp + "." + raw body`, using the full signing secret as the key. Capture the original body bytes before JSON parsing; reserializing JSON changes the signature. The timestamp is Unix seconds for the delivery attempt, not necessarily the event's creation time.

```js
const crypto = require("node:crypto");

function verify(secret, timestamp, rawBody, signature) {
  if (typeof timestamp !== "string" || !/^\d+$/.test(timestamp)) return false;
  const seconds = Number(timestamp);
  if (!Number.isSafeInteger(seconds)) return false;
  if (Math.abs(Date.now() / 1000 - seconds) > 300) return false;
  if (typeof signature !== "string" || !/^sha256=[0-9a-f]{64}$/.test(signature)) return false;
  if (!Buffer.isBuffer(rawBody)) return false;
  const expected = crypto.createHmac("sha256", secret)
    .update(timestamp + ".", "utf8")
    .update(rawBody)
    .digest();
  const received = Buffer.from(signature.slice(7), "hex");
  return received.length === expected.length && crypto.timingSafeEqual(received, expected);
}
```

Reject failed verification. Persist the delivery ID with your queued work and deduplicate it before side effects. Respond with `2xx` within 10 seconds, then do slow work asynchronously. Keep the receiver's clock synchronized for timestamp checks.

## Retries and maintenance

Delivery is at least once. Failures retry after 1 minute, 5 minutes, 15 minutes, 1 hour, 4 hours and 12 hours, up to seven attempts total. Twenty consecutive failures automatically disable the endpoint. Disabled or deleted endpoints do not continue normal retries; re-enabling does not promise replay of abandoned deliveries.

Use **Recent deliveries** and **Send test** to diagnose your receiver. Fix it before re-enabling. **Rotate secret** changes the signing key for subsequent attempts, including retries; coordinate the receiver update. Reconcile missing data through REST rather than relying on webhook ordering or indefinite retention.

See [API keys](/developers/api-keys/) for credentials used by REST actions in Zapier, Make or your own software.
