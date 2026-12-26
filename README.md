# ExpressAi

**The open-source AI assistant that runs a small business from its WhatsApp number.**

It answers customers with the owner's own knowledge, takes orders, sends payment links, books
appointments and picks up voice calls. The owner texts the same number to get reports, set
reminders or have an email drafted.

[Website](https://www.expressai.bot/en) · [Documentation](https://docs.expressai.bot) ·
[Self-hosting](docs/self-hosting/quickstart.md) · [Contributing](CONTRIBUTING.md) ·
[Español](https://www.expressai.bot)

<img src="docs/assets/demo-booking.gif" width="640" alt="Simulated chat: a customer asks a hair salon for a haircut tomorrow, the assistant checks Google Calendar, offers three times and books 17:30">

*Simulated conversation. [Play with it on the website](https://www.expressai.bot/en), no sign-up needed.*

## Try it without a WhatsApp account

You do not need a Meta app to see it work. The dashboard has a test chat that answers from the same
business knowledge as WhatsApp, and carries out no real payments, bookings, or messages. You need
Docker, Docker Compose 2.24 or newer and an Anthropic API key:

```sh
git clone https://github.com/dvianabarbosa/ExpressAi.git
cd ExpressAi
scripts/init-env.sh                                # writes .env with fresh secrets
echo "ANTHROPIC_API_KEY=your-key" >> backend.env   # the model that answers
docker compose up -d --build                       # the first build takes several minutes
```

Then [create the first account](docs/self-hosting/quickstart.md#4-create-the-first-account), open
<http://localhost:3001>, create a bot, and write to it under **Talk to your assistant**. Model calls
are billed to your own key.

## What it does

| For customers | For the owner |
| --- | --- |
| Answers from the business's documents, website and catalog | Reports and metrics by asking for them in WhatsApp |
| Takes orders and sends Stripe payment links | Reminders, calendar events and web research from the same chat |
| Books into Google Calendar and reminds the customer | Drafts emails, and sends them only after a YES |
| Answers WhatsApp voice calls with an AI voice | One inbox where a person can pause the bot and take over |
| Works on WhatsApp, Instagram and web chat | Surveys, announcements, vacation mode, REST API and webhooks |

- **Uses Meta's own WhatsApp Cloud API**, not an unofficial WhatsApp Web client.
- **The owner keeps their number and app.** With Meta's Coexistence, the WhatsApp Business app and
  the assistant share one number.
- **All of it is here.** The dashboard, the WhatsApp engine and the voice agent are the code that
  runs the hosted service, under the [AGPL-3.0](LICENSE).

## Hosted service or your own

ExpressAi is also run as a hosted service by its maintainers. That is the supported way to use it;
access is by invitation, on request at [expressai.bot](https://www.expressai.bot/en).

You can run your own instance too, and no part of it depends on the hosted service. **Self-hosting
is best effort**: there is no service-level promise and no paid support. WhatsApp and Instagram need
a Meta app you own, and Meta's own requirements (business verification, app review, Tech Provider
status for connecting other businesses' numbers) apply to you; the guides spell out what is needed.

| Guide | Covers |
| --- | --- |
| [`quickstart.md`](docs/self-hosting/quickstart.md) | first run, first user, optional parts |
| [`configuration.md`](docs/self-hosting/configuration.md) | what every setting does and what switches on when |
| [`meta-app.md`](docs/self-hosting/meta-app.md) | the Meta app: WhatsApp, Instagram, review |
| [`google.md`](docs/self-hosting/google.md) | Google sign-in, Calendar, Gmail |
| [`stripe.md`](docs/self-hosting/stripe.md) | customer payments and your own plans |
| [`voice.md`](docs/self-hosting/voice.md) | WhatsApp voice calls with LiveKit |
| [`operating.md`](docs/self-hosting/operating.md) | backups, upgrades, migrations |

## Layout

| Directory | Stack | Purpose |
| --- | --- | --- |
| `backend/` | Java 21, Spring Boot 3.4, Maven multi-module, PostgreSQL, Flyway | The API: bots, catalogs, conversations, orders, WhatsApp and Instagram webhooks, billing, the owner assistant. Hexagonal modules: `core-domain`, `core-application`, `adapter-persistence`, `adapter-external`, `adapter-web`, `app-bootstrap` |
| `frontend/` | Next.js 16, React 19, Tailwind, NextAuth, Prisma | The owner dashboard, the public pages, and the routes that sit between the browser and the backend |
| `voice/` | Python, LiveKit Agents | The agent that answers WhatsApp calls |
| `docs-site/` | Astro Starlight | The user documentation site |
| `docs/` | Markdown | Self-hosting guides, user guide, license reports |
| `deploy/` | nginx, Docker, shell | The router in front of the web app and backend, the self-hosting database setup, and the maintainers' own deployment scripts |
| `scripts/` | shell, Python | The pre-publish check, the env-example check and database comparison used by CI |

## Contributing

Bug reports, translations, docs fixes and code are all welcome.
[Open an issue](https://github.com/dvianabarbosa/ExpressAi/issues) if you get stuck installing it:
that is useful feedback, not noise.

[`CONTRIBUTING.md`](CONTRIBUTING.md) lists the prerequisites and the commands to build and test each
part (`mvn verify` for the backend, `npm test` for the frontend, `pytest` for the voice agent,
`npm run build` for the docs site). The backend's own notes are in
[`backend/README.md`](backend/README.md).

Every commit needs a `Signed-off-by` line (`git commit -s`), the
[Developer Certificate of Origin](https://developercertificate.org/). Please read
[`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md) first, and report vulnerabilities privately as described
in [`SECURITY.md`](SECURITY.md), not in a public issue.

## License and name

The code is AGPL-3.0-only: if you run a modified version as a network service, you must offer its
source to the people who use it. Third-party notices are in [`NOTICE`](NOTICE) and
[`docs/licenses/`](docs/licenses/README.md). The name "ExpressAi" and its logo are not covered by
the license; see [`TRADEMARKS.md`](TRADEMARKS.md).
