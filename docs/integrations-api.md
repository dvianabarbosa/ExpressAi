# ExpressAi Integrations: Public API & Webhooks

Third-party integration surface for bots holding the `INTEGRATIONS` capability. Two halves:

- **Outbound webhooks** — ExpressAi POSTs signed JSON events (orders, customers) to URLs you register.
- **Public REST API** — read customers/orders/appointments/products and send messages, authenticated by a per-bot API key.

Both are managed in the dashboard: **Bot → Settings → Integrations** (Webhooks and API access sections). Works out of the box with Zapier/Make/n8n via their generic Webhook and HTTP modules.

## Authentication (REST API)

Create an API key in the dashboard (shown once — store it securely; revoke + recreate to rotate). Send it on every request:

```
Authorization: Bearer xai_...
```

(`X-Api-Key: xai_...` also works.) The key identifies the bot — no bot id in URLs.

- Base URL: `https://<backend-host>/api/v1`
- `401` invalid/revoked key · `403` capability not provisioned · `429` daily quota exceeded (default 10,000 requests/key/day)

## Pagination

List endpoints take `offset` and `limit` (default 50, max 200) and return:

```json
{ "data": [ ... ], "has_more": true, "offset": 0, "limit": 50 }
```

## Resources

### `GET /api/v1/customers`, `GET /api/v1/customers/{id}`

A customer is a conversation with the bot.

```json
{
  "id": "cmcw...", "channel": "whatsapp", "phone": "+34600111222",
  "display_name": "+34600111222", "completed_order_count": 3,
  "first_order_at": "2026-06-01T12:00:00Z", "marketing_opt_out": false,
  "created_at": "2026-05-20T10:00:00Z"
}
```

### `GET /api/v1/orders?status=`

An order is a checkout/payment. `status` filter: `pending`, `completed`, `failed`, `expired`, `refunded`.

```json
{
  "id": "cmcx...", "status": "completed", "customer_id": "cmcw...",
  "amount_minor": 1250, "currency": "EUR",
  "checkout_url": "https://checkout.stripe.com/...",
  "created_at": "...", "completed_at": "..."
}
```

### `GET /api/v1/appointments`

```json
{ "id": "...", "customer_id": "...", "status": "scheduled",
  "appointment_at": "...", "summary": "Corte de pelo", "created_at": "..." }
```

### `GET /api/v1/products`

The bot's Meta catalog products (read-only, served from a 5-minute cache). `id` is the Meta retailer id.

```json
{ "id": "lentejas-7f3a", "name": "Lentejas", "description": null, "amount_minor": 900,
  "currency": "EUR", "stock_quantity": 12, "available": true,
  "image_url": "https://…/lentejas.jpg", "category": "Lunes" }
```

### `POST /api/v1/messages`

Send a free-form text to a customer.

```json
{ "customer_id": "cmcw...", "text": "¡Tu pedido está listo!" }
```

Returns `201` with `{ "id", "customer_id", "text", "created_at" }`.

**24-hour window**: WhatsApp only allows free-form messages within 24h of the customer's last inbound message. Outside it the call returns `422` with code `outside_messaging_window`. Outside the window use `POST /api/v1/template-messages` (below).

### `POST /api/v1/template-messages`

Send an **approved** WhatsApp template to any phone number from the key's bot number — the recipient does not need to be a customer, and nothing is recorded as a conversation.

```
POST /api/v1/template-messages
Authorization: Bearer xai_...
Idempotency-Key: <uuid>
Content-Type: application/json

{"to": "+34611222333",
 "template": "fl_visit_request",
 "language": "es",
 "body_params": ["María", "82.5", "Benihome · 3 hab · 85.5 m²", "mar 20/10 10:00", "K7QD2M"],
 "quick_replies": [{"title": "Aceptar",  "payload": "accept:K7QD2M"},
                   {"title": "Rechazar", "payload": "decline:K7QD2M"}]}

→ 201 {"id": "<wamid>", "status": "sent"}
```

- `quick_replies` is optional. When present it must list **every** quick-reply button of the template, in order, with `title` equal to the approved button label; each `payload` (≤ 256 chars) comes back unchanged as `button_payload` in the `message.received` event.
- `button_params` (optional) is for **one-time-code (Authentication) templates**, whose copy-code button takes the code a second time: send `"body_params": ["483920"], "button_params": ["483920"]`. For such a template it is required, must hold exactly one value (≤ 15 characters) equal to the body code, and `quick_replies` must be omitted. For any other template it must be omitted (`422 invalid_params`).
- `body_params` must match the template's body variable count exactly. Parameters must be single-line text (Meta rejects newlines and tabs).
- `Idempotency-Key` (required, ≤ 128 chars): the same key with the same body within 24 h returns the same `201` and sends nothing; the same key with a different body is `422 idempotency_key_reuse`. Concurrent duplicates send once. A request that fails before Meta accepts it releases the key, so the retry sends.
- Templates are read from the bot's WABA (cached 5 min; a missing name is re-read after 30 s).

Errors are `{"code": "...", "message": "..."}`:

| Status | `code` | When |
|---|---|---|
| 422 | `invalid_recipient` | `to` is not E.164, or Meta says the number cannot receive WhatsApp |
| 422 | `template_not_found` | the template does not exist in that language or is not `APPROVED` on this bot's WABA |
| 422 | `invalid_params` | missing `Idempotency-Key`, wrong parameter count, a button/payload mismatch, malformed JSON |
| 422 | `idempotency_key_reuse` | the key was already used with a different request |
| 401 / 403 | — | missing or invalid key / the bot lacks `INTEGRATIONS` |
| 429 | `rate_limited` / `rate_limit_exceeded` | WhatsApp throttling / the key's daily quota |
| 503 | `unavailable` | temporary: Meta down, token problem, unknown Meta error, an identical request still in flight, or a send whose outcome is unknown |

`400/422` are permanent, `401/403` are an operator problem, `429/5xx` and timeouts are retryable with the same `Idempotency-Key`. `201` is returned only after Meta returned a message id. Logs mask phone numbers (`+•••333`) and never contain parameters or payloads.

**Unknown outcome:** if the call to Meta times out after the request left, the key stays claimed for 5 minutes (retries answer `503`) and is then released — so a retry after that may, in the rare case the first send actually landed, deliver a duplicate. Meta offers no idempotency of its own.

### Web chat relay — `/api/v1/web-chats`

Lets a website chat widget put a visitor in touch with a person: each visitor message is forwarded
to the bot owner's linked admin phone on WhatsApp, and the owner answers by **swipe-replying** to
the forward. Every session is also a conversation with `"channel": "web"` in the dashboard, where
the owner can answer too; the admin phone is optional. Call it from your server, never from the
browser — the API key must not reach a web page.

```
POST /api/v1/web-chats                 {"visitor_name": "Ana", "context": "Visitor: …\nAI: …"}
  → 201 {"id": "<uuid>", "code": "K7QD"}
POST /api/v1/web-chats/{id}/messages   {"text": "Can you automate invoices?"}   (≤ 1 000 chars)
  → 201 {"seq": 42, "delivery": "sent" | "queued" | "received"}
GET  /api/v1/web-chats/{id}/messages?after=41
  → 200 {"data": [{"seq": 43, "direction": "agent", "text": "Yes!", "created_at": "…"}]}
```

`received` means no admin phone is linked: the message is in the dashboard only. `queued` means
the owner's 24-hour WhatsApp window is closed: the message is held (and, once the
`owner_web_chat_alert` template is approved, the owner gets one ping per session) and is delivered
when the owner next writes to the bot. Held messages older than 24 h are dropped. Errors: `404` no
such session, `410 session_expired` (visitor silent > 24 h), `429 rate_limited` (40 messages per
session, 120 per bot per hour). `POST /api/v1/messages` refuses web conversations: a visitor is
answered by a person, from the dashboard or by swipe-reply.


Register endpoints (URL + subscribed events) in the dashboard. URLs must be `https`. Each endpoint gets its own signing secret (`whsec_...`, shown once; rotate from the dashboard).

### Events

| Event | Fires when | `data` |
|---|---|---|
| `customer.created` | first message from a new customer (incl. imports) | customer |
| `customer.updated` | delivered-order recorded, phone label set, referral code assigned | customer |
| `order.created` | checkout session minted | order |
| `order.paid` | Stripe confirms payment | order |
| `order.cancelled` | payment refunded (e.g. batch day cancelled) | order |
| `message.received` | an inbound WhatsApp **text** or **template quick-reply tap** (opt-in: subscribe explicitly; never pre-selected) | message |

`message.received` `data`:

```json
{"message_id": "wamid....", "from": "+34611222333", "text": "Sí" ,
 "button_payload": "accept:K7QD2M", "context_message_id": "wamid....",
 "received_at": "2026-10-20T08:01:02Z"}
```

`from` is E.164; a typed message sets `text` and leaves `button_payload` `null`; a quick-reply tap sets `button_payload` to the exact payload given at send time and `text` to the button title; `context_message_id` is the wamid the user replied to (or `null`). Images, audio, documents, locations, interactive-list picks, orders and reactions never emit it. One event per inbound wamid; the envelope `id` is stable across retries.


### Delivery format

`POST` with `Content-Type: application/json`:

```json
{
  "id": "dlv_abc123",
  "type": "order.paid",
  "created_at": "2026-07-18T09:30:00Z",
  "bot_id": "bot_...",
  "data": { ...order or customer object as above... }
}
```

Headers:

```
X-ExpressAi-Event: order.paid
X-ExpressAi-Delivery-Id: dlv_abc123
X-ExpressAi-Timestamp: 1784367000
X-ExpressAi-Signature: sha256=<hex>
```

### Verifying the signature

`X-ExpressAi-Signature` is `sha256=` + HMAC-SHA256 over `"<timestamp>.<raw body>"` with your endpoint's signing secret. Node example:

```js
const crypto = require("crypto");

function verify(secret, timestamp, rawBody, signatureHeader) {
  const expected = "sha256=" + crypto
    .createHmac("sha256", secret)
    .update(`${timestamp}.${rawBody}`)
    .digest("hex");
  return crypto.timingSafeEqual(Buffer.from(expected), Buffer.from(signatureHeader));
}
```

Reject stale timestamps (e.g. > 5 minutes old) to prevent replays.

### Retries & reliability

- A delivery succeeds on any `2xx` within 10 seconds. Respond fast; do slow work async.
- Failures retry with backoff: 1m → 5m → 15m → 1h → 4h → 12h, then the delivery is dead (7 attempts total).
- **Deduplicate on `X-ExpressAi-Delivery-Id`** — delivery is at-least-once.
- After 20 consecutive failures the endpoint is auto-disabled (visible in the dashboard); fix the receiver and re-enable it.
- "Send test" in the dashboard enqueues a synthetic delivery so you can verify your receiver + signature.

## Zapier / Make quick start

- **Trigger**: use "Webhooks by Zapier → Catch Hook" (or Make's Webhook module), paste the generated URL as an ExpressAi endpoint, pick the events.
- **Action**: use "Webhooks by Zapier → Custom Request" against the REST API with the `Authorization: Bearer xai_...` header — e.g. `POST /api/v1/messages` to text a customer from any Zap.
