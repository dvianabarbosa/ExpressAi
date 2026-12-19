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
