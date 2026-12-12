# ExpressAi Backend

Java + Spring Boot rewrite of the ExpressAi MVP, on Clean Architecture, talking to
**Meta's WhatsApp Business Cloud API** (WABA).

```
core-domain         pure entities + value types + enums (no framework)
core-application    use cases + ports (Spring DI only — no web/db)
adapter-persistence Spring Data JPA against Postgres
adapter-external    HTTP gateways (WABA, Anthropic, OpenAI, Google), system adapters
adapter-web         Spring Web @RestControllers + Spring Security
app-bootstrap       runnable Spring Boot app (the "main partition")
```

Run all tests: `mvn test` (requires Docker for Testcontainers).

## Quick Start

1. Set the runtime env vars:
   ```bash
   DATABASE_URL=jdbc:postgresql://localhost:5432/expressai
   DATABASE_USER=expressai
   DATABASE_PASSWORD=...
   WABA_ACCESS_TOKEN=...
   WABA_APP_SECRET=...
   WABA_VERIFY_TOKEN=...
   ANTHROPIC_API_KEY=...
   APP_BASE_URL=https://<your-ngrok-host>
   ```
2. Start the backend:
   ```bash
   mvn -pl app-bootstrap -am package
   java -jar app-bootstrap/target/app-bootstrap-0.1.0-SNAPSHOT.jar
   ```
   Replace `8080` in step 4 if you run the app on a different port.
3. In Meta, set the webhook callback to `https://<your-ngrok-host>/api/webhooks/whatsapp` and
   use the same `WABA_VERIFY_TOKEN` value.
4. Create a bot with your Meta **Phone Number ID**:
    ```bash
    curl -b jar.txt -X POST http://localhost:8080/api/bots \
      -H 'Content-Type: application/json' \
      -H 'X-XSRF-TOKEN: <from XSRF-TOKEN cookie>' \
     -d '{
       "name": "Concierge",
       "personality": "Friendly, concise, helpful.",
       "whatsappPhoneNumberId": "YOUR_PHONE_NUMBER_ID",
        "displayPhoneNumber": "+34 600 000 099"
      }'
    ```
5. Send a WhatsApp message to the registered business number and watch the reply come back.

To update an existing bot's prompt later, use `PUT /api/bots/{id}` or
`PUT /api/bots/whatsapp/{phoneNumberId}` with the new `personality` text.

---

## Next steps to get a working bot in production

The code is feature-complete for an MVP-shaped WABA deployment. The remaining work is
operational: Meta setup, secrets, database, deployment, and a smoke test.

### 1. Meta App + WABA setup

1. Create a Meta developer account at <https://developers.facebook.com> if you don't have one.
2. Create a **Meta App** of type **Business**.
3. Inside the app, add the **WhatsApp** product.
4. In **WhatsApp → API Setup**:
   - Complete the onboarding for the business line you want to use.
   - Note the **Phone Number ID** (the long numeric `phone_number_id` — this is what
     `BotController` `POST /api/bots` requires as `whatsappPhoneNumberId`).
   - Note the visible **display phone number** in E.164 format (for example `+34...`).
   - Add a recipient phone number for testing (or migrate a production number per Meta's
     onboarding flow).
   - The bot replies to the sender of a WhatsApp message sent to this business line.

#### Register a phone number

If you are starting from a fresh number, finish Meta's WhatsApp phone onboarding first, then
copy the resulting `Phone Number ID`. That ID is what you register in this app when creating
a bot.

Use the create-bot endpoint with that ID:

```bash
curl -b jar.txt -X POST http://localhost:8080/api/bots \
  -H 'Content-Type: application/json' \
  -H 'X-XSRF-TOKEN: <from XSRF-TOKEN cookie>' \
  -d '{
    "name": "Concierge",
    "personality": "Friendly, concise, helpful.",
    "whatsappPhoneNumberId": "YOUR_PHONE_NUMBER_ID",
    "displayPhoneNumber": "+34 600 000 099"
  }'
```

`whatsappPhoneNumberId` must be the Meta `Phone Number ID`, not the visible phone number.
`displayPhoneNumber` is optional, but it helps keep the dashboard readable.
5. Generate a **System User** with permanent access token (the temporary 24h tokens won't
   work past development):
   - Go to **Business Settings → Users → System Users → Add**.
   - Assign the System User to the WhatsApp Business Account with **Full Control**.
   - Generate a token with scopes `whatsapp_business_messaging` and
     `whatsapp_business_management`. Copy this token — it's `WABA_ACCESS_TOKEN`.
6. Capture the **App Secret** from **App Settings → Basic → App Secret**. This is
   `WABA_APP_SECRET` and is used to verify the HMAC signature on every inbound webhook.
7. Pick a **Verify Token** — any high-entropy string you choose. This is `WABA_VERIFY_TOKEN`.

### 2. Webhook subscription

Meta delivers incoming messages and statuses to your webhook URL. The backend exposes:
- `GET /api/webhooks/whatsapp` — handshake (echoes `hub.challenge` if `hub.verify_token`
  matches `WABA_VERIFY_TOKEN`).
- `POST /api/webhooks/whatsapp` — events. Verifies `X-Hub-Signature-256` against the App
  Secret in constant time; returns 401 on mismatch.

To register:

1. Your backend must be reachable on the public internet over HTTPS. For local dev use
   `cloudflared tunnel`, `ngrok`, or `tailscale serve`.
2. In **App → WhatsApp → Configuration → Webhook**, click **Edit**:
   - **Callback URL**: `https://<your-host>/api/webhooks/whatsapp`
   - **Verify token**: the same `WABA_VERIFY_TOKEN` you set in step 1.7.
   - Save. Meta will hit your `GET` endpoint immediately to validate.
3. Once verified, **subscribe** the app to the **`messages`** field. (We currently ignore
   `statuses`/`message_template_status_update` etc. — wire those later if needed.)

### 3. Configuration (env vars)

The bootstrap reads these via `application.yml`. All Spring env-var defaults apply.

```bash
# Database
DATABASE_URL=jdbc:postgresql://localhost:5432/expressai
DATABASE_USER=expressai
DATABASE_PASSWORD=...

# WhatsApp Business Cloud API (Meta)
WABA_GRAPH_BASE_URL=https://graph.facebook.com   # default
WABA_API_VERSION=v21.0                           # default
WABA_ACCESS_TOKEN=EAAB...                        # System User token from step 1.5
WABA_APP_SECRET=...                              # from step 1.6
WABA_VERIFY_TOKEN=...                            # any high-entropy string from step 1.7

# AI
ANTHROPIC_API_KEY=sk-ant-...
ANTHROPIC_MODEL=claude-sonnet-4-20250514         # default; override per release
OPENAI_API_KEY=sk-...                            # used only for Whisper transcription

# Google OAuth (per-bot Calendar/Gmail integrations)
GOOGLE_CLIENT_ID=...
GOOGLE_CLIENT_SECRET=...

# Mail (transactional — verification + password reset)
MAIL_HOST=smtp.example.com
MAIL_PORT=587
MAIL_USER=...
MAIL_PASSWORD=...
MAIL_AUTH=true
MAIL_STARTTLS=true
MAIL_FROM=noreply@your-domain.com

# App
APP_BASE_URL=https://your-domain.com             # used in OAuth redirect + email links
SESSION_COOKIE_SECURE=true                       # required behind HTTPS

# Optional
PROCESSED_MESSAGES_CAPACITY=10000
PORT=8080
```

### 4. Provision the database

The schema is managed by Flyway (`adapter-persistence/src/main/resources/db/migration/`).
On first boot Spring Boot runs `V1__init.sql` and `V2__waba_phone_number_id.sql` against
your `DATABASE_URL`. Just create an empty Postgres database and grant the user it.

```bash
psql -c "CREATE DATABASE expressai;"
psql -c "CREATE USER expressai WITH PASSWORD '...';"
psql -c "GRANT ALL PRIVILEGES ON DATABASE expressai TO expressai;"
```

### 5. Run

```bash
mvn -pl app-bootstrap -am package
java -jar app-bootstrap/target/app-bootstrap-0.1.0-SNAPSHOT.jar
```

For local dev with hot reload: `mvn -pl app-bootstrap -am spring-boot:run`.

Health-check: `curl http://localhost:8080/api/auth/session` should return `401 Unauthorized`
with no body — that confirms the security chain is up.

### 6. Smoke test the full flow

1. **Sign up a user**:
   ```bash
   curl -X POST http://localhost:8080/api/auth/signup \
     -H 'Content-Type: application/json' \
     -d '{"email":"you@example.com","password":"changeme123"}'
   ```
   Click the verification link in the email (or call `/api/auth/verify-email` directly with
   the token).

2. **Log in** (get a session cookie):
   ```bash
   curl -c jar.txt -X POST http://localhost:8080/api/auth/login \
     -H 'Content-Type: application/json' \
     -d '{"email":"you@example.com","password":"changeme123"}'
   ```

3. **Create a bot bound to your registered business number**:
    ```bash
    curl -b jar.txt -X POST http://localhost:8080/api/bots \
      -H 'Content-Type: application/json' \
      -H 'X-XSRF-TOKEN: <from XSRF-TOKEN cookie>' \
      -d '{
        "name": "Concierge",
        "personality": "Friendly, concise, helpful.",
        "whatsappPhoneNumberId": "YOUR_PHONE_NUMBER_ID",
        "displayPhoneNumber": "+15551234567"
      }'
    ```

   - `whatsappPhoneNumberId` is the Meta `Phone Number ID`.
   - `displayPhoneNumber` is the human-readable business line.

4. **Send a WhatsApp message** from the recipient phone to the registered business number.
   Meta delivers a webhook, the backend transcribes (if audio), runs it through Anthropic,
   and replies via WABA.

### 7. Optional: enable Google Calendar / Gmail per bot

The bot can schedule events and send email if the bot owner connects their Google account.

1. In Google Cloud Console, create OAuth 2.0 credentials (Web app type).
2. Add `https://your-domain.com/api/google/callback` as an authorized redirect URI.
3. Set `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` in env.
4. From the dashboard, hit `GET /api/google/authorize?botId=<bot-id>&type=GOOGLE_CALENDAR`
   (or `GMAIL`). The user lands on Google's consent screen and on success is redirected
   back; the integration is persisted with refresh tokens.

### 8. Frontend

The original Next.js dashboard lives at
`/Users/daniloviana/Applications/ai_assistents/lovebot`. Repointing it to this backend
involves:
- Replace `lib/auth.ts` (NextAuth) with calls to `/api/auth/*` here.
- Replace direct Prisma reads in pages with calls to `/api/bots`, `/api/conversations/*`, etc.
- Replace `lib/evolution.ts` callsites — there are none on the frontend that survive the
  WABA migration; the QR-code page can be removed.
- Add the WABA `phoneNumberId` field to the "create bot" form.

That work is its own slice — file under "frontend integration".

---

## Operational notes

- **HTTPS is mandatory in production.** Meta's webhook subscription rejects non-TLS URLs,
  and `SESSION_COOKIE_SECURE=true` is required for login to work behind a load balancer.
- **Rotate the WABA access token** if you switch System Users; the backend reads it once
  at startup.
- **Single-instance state.** `InMemoryRateLimitCounter` and `InMemoryProcessedMessageStore`
  are process-local. To run more than one replica, swap them for Redis-backed adapters
  (the ports are already abstracted; only the adapters need rewriting).
- **Webhook retry semantics.** The webhook always returns 200 on success or downstream
  failure so Meta does not retry. If you need at-least-once durability for the AI pipeline,
  push the parsed `IngestCommand` to a queue inside the controller and ack immediately.
- **Token refresh.** Google access tokens expire after an hour; `GoogleOAuthClient.refresh`
  is implemented but currently only called manually. A scheduled refresh or
  refresh-on-401 retry should be wired before relying on Calendar/Gmail in production.

## Architecture references

- Robert C. Martin, *Clean Architecture* (root of repo).
- Meta WhatsApp Cloud API: <https://developers.facebook.com/docs/whatsapp/cloud-api>.
- Anthropic Messages API: <https://docs.anthropic.com/en/api/messages>.
