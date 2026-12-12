# ExpressAi

ExpressAi gives a small business a complete WhatsApp presence. An AI assistant answers customers
with the owner's own knowledge, and the same number runs the back office: catalogs, orders,
payments, bookings, surveys, announcements, Instagram and AI voice calls. It is built for owners
who run their business from a phone and do not want a settings maze.

The source is released under the [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0-only).

## Hosted service or your own

ExpressAi is also run as a hosted service by its maintainers. That is the supported way to use it.

You can run your own instance too. The repository contains everything needed, and no part of it
depends on the hosted service. **Self-hosting is best effort**: there is no service-level promise
and no paid support. WhatsApp and Instagram need a Meta app you own, and Meta's own requirements
(business verification, app review, Tech Provider status for connecting other businesses' numbers)
apply to you; the guides spell out what is needed.

Start with [`docs/self-hosting/quickstart.md`](docs/self-hosting/quickstart.md):

```sh
cp .env.example .env        # fill in the five required secrets
docker compose up -d --build
```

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

## Developing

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
