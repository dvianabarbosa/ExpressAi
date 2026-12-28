# Manager can use every dashboard tool

## Why

An owner who runs the business from WhatsApp still has to open the dashboard for most work: answering a
customer, sending a campaign, changing opening hours, adding a product. The manager should be able to do
what its owner can do in the dashboard, for that owner's account only.

## What Changes

- The manager reads every dashboard area of the active assistant: contacts, campaigns, templates,
  schedules, catalogue, orders, surveys, documents, notes, Instagram posts, usage and plan.
- It performs the dashboard's actions through the same use cases, after the owner approves the exact change.
- The owner can send a photo or a document to the manager and use it in an action.
- Sign-ins, secrets and payments are never handled in chat. The manager sends the link to the right page.
- A test fails when a dashboard endpoint is added without deciding how the manager treats it.

## Capabilities

### New Capabilities
- `manager-dashboard-tools`: dashboard actions available to the owner's manager.

## Impact

- Backend: owner agent tools, proposals (one new kind), manager media intake. No change to customer agents.
- No new settings. Depends on `manager-own-number` only for the shared number; per-assistant links and
  the dashboard chat get the same tools.
- An older version cannot read the new proposal kind, so a rollback must first close pending ones.
