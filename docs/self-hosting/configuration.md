# Configuration reference

ExpressAi is configured with environment variables. Three files list them, and each variable has a
comment saying what it does and what its default is:

| File | Read by |
| --- | --- |
| [`.env.example`](../../.env.example) | `docker-compose.yml` itself: the required secrets, the public URL, ports, and the build-time identity settings |
| [`backend/.env.example`](../../backend/.env.example) | the backend (Java). Every variable the backend reads is listed there |
| [`frontend/.env.example`](../../frontend/.env.example) | the web app (Next.js). Every variable it reads is listed there |

`scripts/check-env-examples.py` fails when the code reads a variable the examples do not list (or
the reverse), so the examples are the complete list.

Under `docker-compose.yml`, copy the optional lines you need into `backend.env` (backend),
`web.env` (web app) or `voice.env` (voice agent) next to the compose file. The variables the
compose file sets itself (database URL and password, the internal token, `PUBLIC_APP_URL`, the
cookie flag, the encryption key and the renderer secret) come from the root `.env`; do not repeat
them.

A line that starts with `#` in an example file shows an optional variable and its default. A line
without it is needed for the feature it sits under.

## Things that must agree

| Setting | Where | Rule |
| --- | --- | --- |
| `EXPRESSAI_BACKEND_INTERNAL_TOKEN` | backend, web app, voice agent | the same value everywhere (compose does it for you from `.env`; the voice agent reads it as `EXPRESSAI_INTERNAL_TOKEN`) |
| `IG_RENDER_SECRET` (web app) and `INSTAGRAM_LAB_RENDER_SECRET` (backend) | web app, backend | the same value. Compose sets both from `IG_RENDER_SECRET` in `.env`. Without it the Instagram Lab renderer answers 503 to everything |
| `ADMIN_EMAILS` (backend) and `OPERATOR_EMAILS` (web app) | backend, web app | the same addresses: both layers check them. Empty admits nobody |
| `PUBLIC_APP_URL` | backend and web app | the one public URL, no trailing slash. It is baked into the web bundle at build time, so changing it needs `docker compose up -d --build` |
| `EXPRESSAI_SECRET_KEY` | backend | never change it once owners have saved secrets: they become unreadable |
| `WABA_VERIFY_TOKEN` | backend and the Meta app | whatever you choose, entered identically in the app's webhook settings |

## What turns on when

Features are off until the variables that make them work are set. Nothing falls back to someone
else's account.

| Feature | Switched on by |
| --- | --- |
| Signing in with email and password | the web app's `DATABASE_URL`, `NEXTAUTH_*` and the backend token (core). Verification emails need `EMAIL_SERVER_*` and `EMAIL_FROM` |
| Signing in with Google | `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` in `web.env` ([`google.md`](google.md)) |
| Signing in with Facebook | `FACEBOOK_CLIENT_ID`, `FACEBOOK_CLIENT_SECRET` and `NEXT_PUBLIC_FACEBOOK_LOGIN=true` at build time ([`meta-app.md`](meta-app.md)) |
| Platform email (backend) | `MAIL_FROM` plus the `MAIL_*` SMTP settings |
| Operator spend alerts | `SPEND_ALERTS_TO` |
| WhatsApp | `WABA_ACCESS_TOKEN`, `WABA_APP_SECRET`, `WABA_VERIFY_TOKEN`, `META_APP_ID` (and `META_ES_CONFIG_ID` for the Connect button) |
| [Shared WhatsApp manager](#shared-whatsapp-manager) | `MANAGER_WHATSAPP_PHONE_NUMBER_ID` and `MANAGER_WHATSAPP_NUMBER`. Optional `MANAGER_WHATSAPP_WABA_ID` for approved templates |
| Instagram | `IG_APP_ID`, `IG_APP_SECRET`, `IG_REDIRECT_URI`. `INSTAGRAM_ENABLED=false` turns the channel off |
| Instagram Lab (AI posts) | `INSTAGRAM_LAB_ENABLED=true`, the render secret, `ANTHROPIC_API_KEY` for the copy, `GEMINI_API_KEY` for images, and a build with `WITH_CHROMIUM=1` |
| AI replies | `ANTHROPIC_API_KEY`. `OPENAI_API_KEY` for audio transcription, the voicemail announcement and voice calls. Owners cannot add keys of their own: every AI call uses yours |
| Catalog images and files | all four of `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_REGION`, `S3_BUCKET_NAME` |
| Knowledge documents and the inbound photo archive | `DOCUMENTS_S3_BUCKET` plus credentials and region (they default to the catalog ones). **Always set your own bucket**: the built-in default names a bucket that belongs to the original operator |
| Google Calendar and Gmail for owners | `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` in **both** `web.env` and `backend.env` (the same client as sign-in) |
| Customer payments (Stripe Connect) | `STRIPE_API_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_CONNECT_CLIENT_ID`, `STRIPE_OAUTH_REDIRECT_URL` ([`stripe.md`](stripe.md)) |
| Paid plans for your own customers | `BILLING_STRIPE_API_KEY` ([`stripe.md`](stripe.md)); webhooks and prices as listed there |
| Default plan for accounts without a paid subscription | `EXPRESSAI_DEFAULT_PLAN` (`FREE`, `BASIC`, `PRO`, `BUSINESS`, case-insensitive). When unset: `BUSINESS` (unlimited) when billing is off, `FREE` when billing is configured. Set to `FREE` explicitly on an instance that sells plans |
| Voice calls | `VOICE_SIP_HOSTNAME` plus the `voice` profile ([`voice.md`](voice.md)) |

`GET /api/instance/features` on the web app returns which of these the instance has turned on. The
dashboard uses it to hide what would not work, so it is also a quick check after editing a file.

## Shared WhatsApp manager

Leave the three settings empty to keep per-assistant linking. To offer one WhatsApp contact for
all owners, register a dedicated Cloud API number in the [same Meta app](meta-app.md). Subscribe
its WABA to the existing webhook and give the system user access. The backend uses the existing
`WABA_ACCESS_TOKEN`, signature secret and verification token. Use a number no assistant
has, or let the one assistant that already has it share it, as described below.

Set these in `backend.env` and restart the backend.

| Setting | Value |
| --- | --- |
| `MANAGER_WHATSAPP_PHONE_NUMBER_ID` | Meta's phone number ID for the dedicated number |
| `MANAGER_WHATSAPP_NUMBER` | International phone digits for the dashboard's `wa.me` link, including country code, without spaces or a plus sign |
| `MANAGER_WHATSAPP_WABA_ID` | Optional WhatsApp Business Account ID for template lookup on this number |
| `MANAGER_WHATSAPP_ASSISTANT_ID` | Optional id of the assistant already connected to this number. The manager then serves only that assistant's account |

The first two settings must be supplied together. A partial pair prevents startup. Check
`managerWhatsapp` on `GET /api/instance/features`. Enable platform SMTP and `MAIL_FROM` and check
the public app URL. Only the login address receives the confirmation link. The dashboard code
lasts ten minutes and the email link lasts fifteen. Treat confirmation URLs as credentials and
exclude them from proxy access logs. The hourly guess and unknown-sender limits and webhook
deduplication run in process, so use a single backend instance.

Owners can manage assistants before connecting any customer number. Confirming moves matching
per-assistant links on that account to the shared number. Existing links to other phones still
receive that assistant's alerts. Test first with an operator account. Send a question, choose an
assistant, switch with `/bots`, and verify delivery for the other assistant. Use `/reset` to clear
the active chat's memory and `/unlink` to remove account access.

### Sharing the number with an assistant

Set `MANAGER_WHATSAPP_ASSISTANT_ID` when the number already belongs to an assistant, such as the one
that answers visitors of your website. Linked phones reach the manager. Everyone else keeps reaching
that assistant. Without the setting the manager takes over the whole number and that assistant stops
answering.

A shared number manages only the account that owns that assistant, because whoever runs the assistant
can also read the chats on its number. Every other account gets a number from the list below.

If the number is also open in the WhatsApp Business app (Coexistence), whoever holds that phone sees
the chats with the manager, including customers' data. Use a number that is only on
the API if that is not acceptable. The phone with that number cannot link itself.

### A number for each account

An operator adds manager numbers in the dashboard under **Manager numbers** (`/dashboard/admin/manager-numbers`,
operators only). A number serves one account unless you raise its limit. An account gets the free
number that was added first when it opens its account page or creates an assistant. Without a free
number it waits, the first address in `ADMIN_EMAILS` gets one email, and the owner can still link a phone to each
assistant. A number you add goes to the account you choose, or to the one that has waited longest.

**Sign-up from the landing page.** With platform mail and a manager number list (or one manager number for
everyone), the landing page asks visitors for their phone and the free number writes to them. Anyone can then open
an account by proving an email in the chat, without **Access requests**. The message is a second template,
`manager_start`, which Meta must approve on each WhatsApp account; **Manager numbers** shows its status and
submits it. Meta also needs a payment method on that WhatsApp account. Without a free number visitors wait in
order and the first address in `ADMIN_EMAILS` gets an email. The site writes to at most 50 visitors a day.

To set up a customer by hand:

1. Add and verify the number in WhatsApp Manager, in your own business and not the customer's. Set its
   display name and picture there. Do not open the number in WhatsApp or WhatsApp Business. The phone or
   SIM is only needed to receive Meta's verification code, but keep the line active.
2. In Meta's business settings, give your system user full control of the number's WhatsApp account.
3. Wait until the customer has created their account. Approve their email under **Access requests** first if
   sign-up is by invitation. A number added earlier goes to the first account that needs one.
4. Copy the phone number ID and the WhatsApp Business Account ID into the page. WhatsApp Manager shows the
   first in the number's settings. The second is the ID of the WhatsApp account in the business settings, not the
   business ID. Under **Give to**, choose the customer. Meta has to confirm both IDs, and that no
   phone app holds the number. For a number that is not registered yet, type a new six-digit PIN and
   keep it: the server does not store it.
5. Write to the number from a phone that is not linked to it. It answers with the link to the account page, at
   most once an hour for each phone. If nothing arrives, check the webhook before going on.
6. Ask the customer to reload the dashboard, open **Account** and select **Link my phone** under
   **Manage from WhatsApp**. They send the message from their personal WhatsApp and confirm by email.
7. Have them ask a question, send a voice note, and decline and approve a small change.

If the customer sees "Something went wrong" under **WhatsApp admin access**, their page was open before
they got the number. That card links a single assistant, which the server refuses once the account has a
number of its own. Reloading the page shows the right card.

Meta limits how many numbers a business can have. Check your limit in WhatsApp Manager before buying more.

Taking a number back unlinks its phone and gives the number to the next account in line. The earlier
chat stays out of reach of the next account.

### Writing first to a new customer

An account with no assistant sees the admin assistant on its first screen. The owner types their business
number and drops the assistant on the phone. The account's manager number then sends one message, and the
phone is linked when its holder answers with the button. This first link needs no confirmation email.

WhatsApp only allows that message once Meta has approved it, separately for the WhatsApp account of each manager
number. Adding a number sends the message to Meta (`manager_welcome`, category `UTILITY`, language
`es_ES`). **Manager numbers** shows Meta's answer and a button to send it again. Until it says `APPROVED`, the
owner writes first, with a code. The message is in Spanish.

An owner cannot create an assistant until the admin assistant is linked to their phone. Keep one free number
on the list: without one, a new customer waits and cannot create anything.

### Delivery outside the 24-hour window

The last inbound message opens the window across the account. Without a WABA ID or an approved
template in the required language, pending notifications wait for the owner to write again.
Background reports wait for free-form delivery. Conversation events expire after 24 hours and
website sessions have their own expiry. Moving an existing phone can therefore delay alerts.

Submit utility templates yourself in WhatsApp Manager. The backend never submits manager
templates. Use a dedicated WABA if your assistant templates have the same names. Start the body
with `*{{1}}*` and a line break to show the assistant name. Use the existing language mapping
(`en` for English, `es` otherwise). The following body variables are positional.

| Template | Variables in order |
| --- | --- |
| `owner_activity_alert` | Assistant name, distinct conversations, new customers, handoffs |
| `owner_email_reply_alert` | Assistant name, sender, subject |
| `owner_web_chat_alert` | Assistant name |
| `owner_reminder` | Assistant name, reminder note (up to 160 code points) |

To switch off routing, clear the settings and restart. V4 and stored links remain. Unlink first
if access should be revoked permanently. An older binary cannot read `MANAGER` conversations.
Back up the database before downgrading. Only if you accept losing these threads, remove them
with `DELETE FROM conversations WHERE channel = 'MANAGER'` before starting an older binary.

## Public identity of your instance

The public pages and legal texts say "the operator of this instance" until you set who you are:
`NEXT_PUBLIC_OPERATOR_NAME`, `NEXT_PUBLIC_CONTACT_EMAIL`, `NEXT_PUBLIC_CONTACT_PHONE`,
`NEXT_PUBLIC_CONTACT_WHATSAPP` and `NEXT_PUBLIC_ANALYTICS_IDS`. Leave one empty and its feature
disappears (no analytics script, no WhatsApp button). These are compile-time values: they are
visible to every visitor and need a rebuild.

`NEXT_PUBLIC_SOURCE_URL` is where the landing's "source code" links point. Left empty it is the
upstream repository. If you run a modified copy, AGPL-3.0 §13 asks you to offer your users that
modified source: set it to your fork.

You are responsible for the legal pages you publish under your own name. The shipped privacy
policy, terms of service and data-deletion pages are not legal advice: have them reviewed for your
jurisdiction and your own data handling. Meta, Google and Stripe each ask for their URLs.

## Spend and allowance

Every account has a monthly allowance of AI spend, in USD, set per plan:
`SPEND_CAP_FREE_USD`, `SPEND_CAP_BASIC_USD`, `SPEND_CAP_PRO_USD` and `SPEND_CAP_BUSINESS_USD`. An
amount you set is used as it is, `0` meaning no AI for that plan. A plan you leave empty gets the
hosted default when `BILLING_STRIPE_API_KEY` is configured ($2 FREE, $5 BASIC, $15 PRO, $40
BUSINESS), and no cap at all when billing is off, so a self-hosted instance without billing never
stops an owner's assistant. An account with no plan uses the FREE amount. The backend logs the
allowance of each plan once at startup. `SPEND_ALERT_DAILY_USD` and `SPEND_ALERT_MONTHLY_USD` are
the thresholds that email `SPEND_ALERTS_TO`. The prices behind the estimates (`SPEND_WEB_SEARCH_USD`,
`SPEND_VOICE_USD_PER_MINUTE`) are rough defaults: measure your own provider costs and set them.

## Account plans and limits

`EXPRESSAI_DEFAULT_PLAN` in `backend.env` (`FREE`, `BASIC`, `PRO` or `BUSINESS`, case-insensitive) sets the plan of every account that has no paid subscription. When unset, it defaults to `BUSINESS` (unlimited assistants and AI replies) on a self-hosted instance without billing, and to `FREE` (one assistant and 100 replies/month) on an instance where `BILLING_STRIPE_API_KEY` is configured. Set it to `FREE` explicitly on an instance that sells plans. The backend logs the plan it uses, and why, once at startup.
