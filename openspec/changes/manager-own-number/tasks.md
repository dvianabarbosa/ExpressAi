# Tasks

## 1. Foundation
- [x] 1.1 Configuration with fail-fast on a half-set pair, `managerWhatsapp` in `/api/instance/features`; verify tests for none, one, both
- [x] 1.2 Migration V4, repositories, `<digits>@manager` address and MANAGER channel; verify persistence ITs, including uniqueness and cascades
- [x] 1.3 Hide MANAGER wherever DASHBOARD is hidden (inbox, metrics, contacts, broadcasts, API); verify by checking each use of the channel
- [x] 1.4 Refuse the manager's phone number id in every connect path; verify a test per path

## 2. Linking
- [x] 2.1 Mint, status and unlink per account; verify tests for prerequisites and code format
- [x] 2.2 Code matching with lockout, emailed confirmation, phone of another account; verify a test per scenario
- [x] 2.3 Confirm: bind, remove same-phone assistant links, teardown on replace, alerts by email, welcome; verify tests

## 3. Chat
- [x] 3.1 Route the manager's phone number id to its own service before any customer path; verify the customer path is never called
- [x] 3.2 Assistant choice, held text, list paging, `/bots`, name match, picker tool; verify a test per scenario
- [x] 3.3 Text, voice, `/reset`, `/unlink`, typed YES/NO and buttons on manager threads; verify tests with two accounts
- [x] 3.4 Unknown phones; verify no store, download or model call

- [x] 3.5 Share the number with one named assistant; verify that unlinked phones reach it untouched and linked ones never do
- [x] 3.6 Keep manager messages private after unlinking, and fix the findings of the independent review, each with a regression test

## 4. Delivery
- [x] 4.1 `OwnerLines` and delivery from the manager number with the assistant's name; verify alerts, reminders, reports, email notices and web chat forwards
- [x] 4.2 Window from the link, templates from the manager's WABA; verify inside, outside with and without template

## 5. Dashboard
- [x] 5.1 Card with button, QR, code, status and unlink on the account page and Integrations tab, in en, es, va; verify lint, build and phone-sized screens
- [x] 5.2 Confirmation page for account links; verify locally

## 6. Finish
- [x] 6.1 `CLAUDE.md` and `docs/self-hosting`; verify every setting is documented
- [x] 6.2 All backend tests, persistence ITs, context load, frontend lint, build and tests green
- [ ] 6.3 With the real number: link, choose, ask by text and voice, approve, alert, unlink

## 7. Second review
- [x] 7.1 Protect both sides and former phone IDs, preserve self-chat controls and isolate employee relay and voice context
- [x] 7.2 Separate privacy from live work, pin selection, preserve held questions and resume outstanding scans and effects
- [x] 7.3 Check provider time and link generation, reload after voice, consume legacy confirmations conditionally
- [x] 7.4 Keep remote calls outside claims and bot locks, submit committed tasks and check employee delivery
- [x] 7.5 Retain subscription identity, reminder audience, unanswered bursts, accepted report progress and greeting read state
- [x] 7.6 Add regression tests and PostgreSQL integration cases for the revised behavior
- [x] 7.7 Compile and run the backend suite and PostgreSQL integration tests against unpublished V4
- [x] 7.9 Move links and protection when the number gets a new Meta id, and keep owner reminders from calls
- [ ] 7.8 Track and aggregate delivery status for all chunks of one logical reply
