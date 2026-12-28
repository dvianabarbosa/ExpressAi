# Proposal

## Why
Sign-up is invite-only. Requests for access are stored and emailed to the operator, but granting one needs a hand-made API call or SQL.

## What Changes
- An operator page lists who asked for access and lets the operator approve them, take back an unused approval, or add an email directly.
- It uses the existing allowed-email API. No database change.

Not in this change: emailing the approved person, declining or deleting requests.

## Capabilities
### New Capabilities
- `operator-access-requests`: seeing and granting requests for access.

## Impact
One web API route, one operator page, a sidebar link, the self-hosting quickstart.
