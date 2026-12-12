---
title: REST API reference
description: Public endpoints, authentication, pagination, resource fields, messages, template sends and the web chat relay.
---

The public API uses `/api/v1` on your ExpressAi API host. Set `API_BASE` to that full HTTPS base URL and `EXPRESSAI_API_KEY` to a per-bot key in your server environment. Do not use the documentation host. All routes below are relative to that base; there is no bot ID segment.

## Authentication and pagination

Send `Authorization: Bearer xai_...` or `X-Api-Key: xai_...`. A nonempty Bearer token takes precedence. Every bot has API access.

```bash
curl --fail-with-body "$API_BASE/customers?offset=0&limit=50" \
  -H "Authorization: Bearer $EXPRESSAI_API_KEY"
```

All four list endpoints accept integer `offset` and `limit`. Missing or negative `offset` becomes `0`. Missing or less-than-one `limit` becomes `50`; values above `200` become `200`. Successful lists return `200`:

```json
{"data": [], "has_more": false, "offset": 0, "limit": 50}
```

Advance by the returned `offset + limit` until `has_more` is false. An offset beyond the result count is returned as the result count. There are no cursor, date-range or sort parameters. Lists can change while paging; do not treat pages as a transaction snapshot. IDs are opaque strings. Timestamps are ISO 8601 strings; nullable fields can be JSON `null`.

## Customers

`GET /customers` lists visible conversations. `GET /customers/{id}` returns one customer object, not a pagination envelope, or `404` with an empty body when absent or belonging to another bot. A customer represents a conversation, not a cross-channel person.

| Field | Type and meaning |
| --- | --- |
| `id` | String; conversation/customer ID |
| `channel` | String; `whatsapp`, `instagram` or `web` |
| `phone` | String or null; display phone |
| `display_name` | String or null; external username, otherwise display phone; not the WhatsApp profile name |
| `completed_order_count` | Integer; recorded completed-order count |
| `first_order_at` | Timestamp or null |
| `marketing_opt_out` | Boolean |
| `memory` | Object of string keys and string values; `{}` when empty |
| `created_at` | Timestamp |

```json
{"id":"customer_example","channel":"whatsapp","phone":null,"display_name":null,"completed_order_count":0,"first_order_at":null,"marketing_opt_out":false,"memory":{},"created_at":"2026-09-09T10:00:00Z"}
```

## Orders

`GET /orders` lists checkout/payment records. Optional `status` accepts `pending`, `completed`, `failed`, `expired` or `refunded`, case-insensitively with surrounding whitespace ignored. Blank means no filter; unknown values return `400`.

| Field | Type and meaning |
| --- | --- |
| `id` | String; payment ID |
| `status` | One of the lowercase statuses above |
| `customer_id` | String; conversation ID |
| `amount_minor` | Integer or null; smallest currency units |
| `currency` | String or null |
| `checkout_url` | String or null; Stripe checkout URL |
| `created_at` | Timestamp |
| `completed_at` | Timestamp or null |

`completed` is the payment status, not proof of physical delivery. This endpoint has no order-creation, refund or line-item contract.

## Appointments

`GET /appointments` lists appointment records, not a live Google Calendar event search.

| Field | Type and meaning |
| --- | --- |
| `id` | String; appointment ID |
| `customer_id` | String; conversation ID |
| `status` | `scheduled`, `reminded` or `cancelled` |
| `appointment_at` | Timestamp |
| `summary` | String |
| `created_at` | Timestamp |

`reminded` records reminder processing, not attendance. There is no status filter or appointment-write endpoint in this API.

## Products

`GET /products` reads the bot's Meta catalog through a five-minute cache. Dashboard writes and stock changes invalidate the cache. The product ID is the stable Meta retailer ID, not a Stripe product ID.

| Field | Type and meaning |
| --- | --- |
| `id` | String; retailer ID |
| `name` | String |
| `description` | String or null |
| `amount_minor` | Integer; price in smallest currency units |
| `currency` | String |
| `stock_quantity` | Integer or null; Meta inventory |
| `available` | Boolean |
| `image_url` | String or null |
| `category` | String or null |

There are no public product-write or individual product, order or appointment GET routes.

## Send a message

`POST /messages` accepts JSON with required, nonblank `customer_id` and `text`. Text is limited to 4,096 characters. The customer must belong to the key's bot. A phone number or Instagram handle cannot replace the customer ID.

```bash
curl --fail-with-body "$API_BASE/messages" \
  -H "Authorization: Bearer $EXPRESSAI_API_KEY" \
  -H "Content-Type: application/json" \
  --data '{"customer_id":"customer_example","text":"Your order is ready."}'
```

Successful requests return `201`:

```json
{"id":"message_example","customer_id":"customer_example","text":"Your order is ready.","created_at":"2026-09-09T10:00:00Z"}
```

Messages follow the conversation's WhatsApp or Instagram channel. API sends do not pause the bot for human takeover. This endpoint is not a consent check or a cold-outreach facility: respect opt-outs and platform rules yourself.

WhatsApp free-form sends require a customer inbound message within the last 24 hours; otherwise the API returns `422` with `error: outside_messaging_window`. Outside the window, use **Send a template** below instead. Instagram remains subject to Meta's messaging restrictions; this API does not provide the same local window error guarantee for Instagram. It cannot start a conversation with a searched handle. Web-chat conversations are refused: a website visitor is answered by a person, through the web chat relay (below) or the dashboard. This endpoint has no idempotency key; check the conversation after an ambiguous timeout before retrying a POST.

## Send a template

`POST /template-messages` sends an **approved** WhatsApp template from the bot's number to any phone number. The recipient does not need to be an existing customer, and nothing is recorded as a conversation. You remain responsible for having the recipient's consent.

```bash
curl --fail-with-body "$API_BASE/template-messages" \
  -H "Authorization: Bearer $EXPRESSAI_API_KEY" \
  -H "Idempotency-Key: 6f1c2b9e-0d4a-4c1e-9f57-2a8e3d1b7c40" \
  -H "Content-Type: application/json" \
  --data '{"to":"+34611222333","template":"visit_request","language":"es","body_params":["María","Tue 20/10 10:00","K7QD2M"],"quick_replies":[{"title":"Accept","payload":"accept:K7QD2M"},{"title":"Decline","payload":"decline:K7QD2M"}]}'
```

Success returns `201` with `{"id":"<WhatsApp message id>","status":"sent"}`, only after Meta accepted the message.

| Field | Rules |
| --- | --- |
| `to` | Required; E.164 phone number, such as `+34611222333` |
| `template`, `language` | Required; an `APPROVED` template on this bot's WhatsApp Business Account in that language |
| `body_params` | Must match the template's number of body variables exactly; single-line text, no newlines or tabs |
| `quick_replies` | Optional. If present, list **every** quick-reply button of the template, in order, with `title` equal to the approved label. Each `payload` (up to 256 characters) comes back unchanged in the [`message.received`](/developers/webhooks/) webhook |
| `button_params` | Only for one-time-code (**Authentication**) templates: send the code in both `body_params` and `button_params`, for example `["483920"]` in each. Exactly one value of up to 15 characters, equal to the body code; omit `quick_replies`. Any other template rejects it |

The `Idempotency-Key` header is required (up to 128 characters). Repeating the same key with the same body within 24 hours returns the original `201` and sends nothing; the same key with a different body returns `422 idempotency_key_reuse`. A request that fails before Meta accepts it releases the key, so retrying with the same key sends. If the call to Meta times out after leaving, the key stays claimed for five minutes (retries get `503`) and is then released; in that rare case a later retry may deliver a duplicate, because Meta has no idempotency of its own.

Templates are read from the bot's WhatsApp Business Account and cached for five minutes. Create them under [Settings, Templates](/settings/templates/).

Errors on this endpoint use `{"code":"...","message":"..."}`:

| Status | `code` | When |
| --- | --- | --- |
| `422` | `invalid_recipient` | `to` is not E.164, or WhatsApp says the number cannot receive messages |
| `422` | `template_not_found` | The template does not exist in that language or is not approved |
| `422` | `invalid_params` | Missing `Idempotency-Key`, wrong parameter count, button or payload mismatch, malformed JSON |
| `422` | `idempotency_key_reuse` | The key was already used with a different request |
| `429` | `rate_limited` / `rate_limit_exceeded` | WhatsApp throttling / the key's daily quota |
| `503` | `unavailable` | Temporary: WhatsApp unavailable, an identical request still in flight, or an unknown outcome |

`422` is permanent: fix the request. `429`, `5xx` and timeouts can be retried with the same `Idempotency-Key`.

## Web chat relay

The `/web-chats` endpoints let your website's chat widget put a visitor in touch with a person. Each visitor message is forwarded to the bot owner's [linked WhatsApp number](/owner-assistant/link-number/), and the owner answers by swipe-replying to it; see [answer website visitors](/owner-assistant/capabilities/). Every session also appears in the dashboard inbox with a **Web** badge, where the owner can answer too, so a linked number is optional. Call these endpoints from your server, never from the browser: the API key must not reach a web page.

```http
POST /web-chats                  {"visitor_name": "Ana", "context": "Visitor: …\nAI: …"}
  → 201 {"id": "<session id>", "code": "K7QD"}
POST /web-chats/{id}/messages    {"text": "Can you automate invoices?"}
  → 201 {"seq": 42, "delivery": "sent"}
GET  /web-chats/{id}/messages?after=41
  → 200 {"data": [{"seq": 43, "direction": "agent", "text": "Yes!", "created_at": "…"}]}
```

`visitor_name` and `context` (for example, the conversation the visitor already had with your own widget) are optional. Visitor messages are limited to 1,000 characters. Poll `GET …/messages` with the highest `seq` you have seen to collect the owner's replies.

`delivery` is `sent` when the owner received it on WhatsApp, `queued` when the owner's 24-hour window is closed (it is held, and delivered when the owner next writes to the bot), or `received` when no owner number is linked (dashboard only). Held messages older than 24 hours are dropped.

Errors: `404` no such session, `410 session_expired` (visitor silent for more than 24 hours), `429 rate_limited` (40 messages per session, 120 per bot per hour).

## Errors

| Status | Meaning |
| --- | --- |
| `400` | Invalid fields or order status; `validation_error` or `bad_request` |
| `401` | Missing, invalid or revoked API key |
| `403` | Required capability unavailable |
| `404` | Resource not found for this bot |
| `410` | Web chat session expired |
| `422` | WhatsApp service window closed, or a template-send error |
| `429` | Per-key daily quota exceeded (default 10,000 requests), or a web chat or WhatsApp rate limit |

Handled application errors have `error` and `message`; validation can include `details`. Template sends use `code` and `message` instead. Do not assume every error has the same envelope: customer GET can return an empty `404`, and rate limiting returns only `{"error":"rate_limit_exceeded"}`. Provider or network failures can also occur; a successful request is not a read receipt.

Manage credentials with [API keys](/developers/api-keys/) and receive signed events with [webhooks](/developers/webhooks/).
