# instance-configuration Specification

## Purpose

Lets any operator run the platform, hosted or self-hosted, from its own configuration alone. No
identity, address, domain or tracking id belonging to the original operator is built into the
code, and a setting left unset turns its feature off instead of borrowing someone else's value.

## Requirements

### Requirement: Operator access comes only from configuration
Operator-only pages and endpoints (cross-account admin, allowed-emails, spend, attaching a number already in a WABA) SHALL admit only sign-in identities listed in the instance's operator configuration. The list is read on the server and checked by both the web app and the backend; no identity is built into the code.

#### Scenario: A configured operator signs in
- **WHEN** an account whose sign-in email is in the operator list opens the spend page
- **THEN** the page loads and the operator links show in the sidebar

#### Scenario: An account outside the list
- **WHEN** an account whose email is not in the operator list calls an operator endpoint directly
- **THEN** the backend answers 403 and the web app shows no operator links

#### Scenario: No operator configured
- **WHEN** the operator list is empty or unset
- **THEN** no account can reach any operator page or endpoint, and the rest of the dashboard works normally

### Requirement: The operator list is not exposed to the browser
The configured operator identities SHALL NOT appear in client bundles, public pages or unauthenticated responses. The browser learns only whether the signed-in account is an operator.

#### Scenario: Inspecting the client bundle
- **WHEN** anyone downloads the web app's JavaScript bundles
- **THEN** no operator email address is found in them

### Requirement: Platform notification recipients and sender come from configuration
Spend alert emails, the daily spend digest and every platform-sent email SHALL use recipient and sender addresses from configuration only. While a recipient is unset, the emails that would go to it are not sent and the instance logs that once at startup.

#### Scenario: Spend alerts without a recipient
- **WHEN** an instance runs with no spend-alert recipient configured and a daily threshold is crossed
- **THEN** no alert email is sent, the threshold is still recorded, and the admin spend page still shows the spend

#### Scenario: A configured sender
- **WHEN** an operator sets the platform sender address and a cap email goes to an owner
- **THEN** the email is sent from that address

### Requirement: Public URLs come from configuration
Links the platform builds for owners and providers (dashboard links in emails, OAuth callbacks, webhook URLs, landing and legal links) SHALL use the instance's configured public URLs. No ExpressAi domain is used unless an operator configures it.

#### Scenario: A self-hosted instance sends a cap email
- **WHEN** an instance at `https://bots.example.org` emails an owner who reached 80 % of the allowance
- **THEN** the email links to the AI keys page under `https://bots.example.org`

### Requirement: Analytics are off unless configured
The web app SHALL load no analytics or tracking script unless the instance configures an analytics id for the host being served. Cookie-consent gating still applies when one is configured.

#### Scenario: No analytics configured
- **WHEN** a visitor opens any page of an instance with no analytics id
- **THEN** no analytics script is requested and no analytics cookie is set

#### Scenario: Analytics configured for one host
- **WHEN** an analytics id is configured for `www.example.org` and a visitor accepts cookies there
- **THEN** the analytics script loads on that host only

### Requirement: Features that need missing credentials are off
A feature that depends on a provider credential the instance has not configured SHALL be unavailable in the dashboard with a plain explanation, and SHALL NOT fail at runtime. This covers Meta WhatsApp and Instagram, Google OAuth, Stripe Connect, LiveKit voice, S3 storage, platform AI keys and platform mail.

#### Scenario: No platform AI keys
- **WHEN** an instance has no platform Anthropic key and an owner without their own key opens the test chat
- **THEN** the panel tells the owner to add their Anthropic key and links to the AI keys settings, the same way it does for an owner past the allowance

#### Scenario: No LiveKit configured
- **WHEN** an instance has no voice credentials configured
- **THEN** the voice calls switch is shown disabled with an explanation, and no Meta calling settings are changed

### Requirement: A new instance builds its schema from an empty database
On first start against an empty Postgres database, the backend SHALL create the complete current schema and the reference rows it needs, with no manual SQL step. Later releases SHALL apply only the migrations added since the instance's current version.

#### Scenario: A fresh install
- **WHEN** the backend starts for the first time against an empty database
- **THEN** it creates the whole schema, starts normally, and a new owner can sign up and create an assistant

#### Scenario: Upgrading an existing instance
- **WHEN** an instance already at the current schema starts with a release that adds one migration
- **THEN** only that migration runs, and no existing data is changed by the baseline
