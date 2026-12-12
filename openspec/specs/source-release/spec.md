# source-release Specification

## Purpose

Defines what the public source repository must contain and must never contain, and the check
every publication passes. Publishing the code then never leaks credentials, customers' or
prospects' data, or the operator's private infrastructure.

## Requirements

### Requirement: The source is licensed AGPL-3.0
The public repository SHALL carry the AGPL-3.0 license text at its root. Every buildable module SHALL declare `AGPL-3.0-only` (or `-or-later`, as chosen once for the whole repository) in its package metadata.

#### Scenario: Reading the license
- **WHEN** anyone opens the public repository's root
- **THEN** a `LICENSE` file with the AGPL-3.0 text is present, and the backend and web app metadata name the same license

### Requirement: Bundled third-party content is attributed
Every third-party asset shipped in the repository (fonts, images, vendored code) SHALL be listed in a `NOTICE` file with its license. Content whose license does not allow redistribution under AGPL-3.0 SHALL NOT be in the repository.

#### Scenario: A vendored file with an unknown license
- **WHEN** a release candidate contains third-party files whose license is unknown or incompatible
- **THEN** they are removed or replaced before publication, and `NOTICE` lists only what remains

### Requirement: Dependencies are license-compatible
Runtime dependencies of the backend, web app and voice agent SHALL have licenses compatible with distribution under AGPL-3.0. A dependency report SHALL be produced for each release.

#### Scenario: An incompatible dependency
- **WHEN** the dependency report shows a runtime dependency under a license that cannot be combined with AGPL-3.0
- **THEN** the release is held until the dependency is replaced or removed

### Requirement: The public repository contains no credentials
No commit in the public repository SHALL contain a real credential: API keys, tokens, passwords, private keys, signing secrets or connection strings with passwords. Test fixtures SHALL use values that are obviously fake.

#### Scenario: A real key is pushed
- **WHEN** a push to the public repository adds a string that matches a credential pattern and is not on the allow-list of known fake fixtures
- **THEN** the publication check fails and names the file and line, without printing the value

### Requirement: The public repository contains no personal or customer data
The public repository SHALL NOT contain any of these:
- private IP addresses or hostnames,
- cloud account ids,
- payment-provider account ids,
- real phone numbers, or personal and operator email addresses,
- customer bot prompts, or prospect and marketing research about named businesses or people.

#### Scenario: A real phone number in a test
- **WHEN** a test fixture uses a phone number on the denylist of real numbers
- **THEN** the publication check fails, and the fixture must use a fictitious number instead

#### Scenario: A customer named in code
- **WHEN** a source comment or string names a customer business on the denylist
- **THEN** the publication check fails

### Requirement: Private operator material stays out of the public repository
Marketing material, prospect files, customer bot prompts, operator runbooks naming production hosts, internal design notes with production details, and agent tooling for the operator's own accounts SHALL live outside the public repository.

#### Scenario: Looking for a production host
- **WHEN** anyone searches the public repository for the production server's address or SSH details
- **THEN** nothing is found, and deployment docs describe a generic host

### Requirement: Every publication passes the scan gate
Every push and pull request to the public repository SHALL run the credential scan and the denylist scan over the commits it adds. A hit SHALL block the merge. The denylist itself SHALL NOT be stored in the public repository in plain form.

#### Scenario: A clean pull request
- **WHEN** a pull request adds no credential and no denylisted value
- **THEN** the gate passes and the pull request can be merged

#### Scenario: Reading the denylist
- **WHEN** anyone browses the public repository or its CI configuration
- **THEN** the denylisted values (IPs, numbers, names) cannot be read there

### Requirement: The project documents how to report a vulnerability
The public repository SHALL include a security policy with a private reporting channel and the response expected. Vulnerabilities SHALL NOT need to be reported in public issues.

#### Scenario: A researcher finds a vulnerability
- **WHEN** someone finds a vulnerability and opens the repository
- **THEN** `SECURITY.md` tells them where to report it privately and what happens next
