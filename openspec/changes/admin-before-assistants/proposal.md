# Proposal

## Why
The admin assistant is how an owner runs everything from WhatsApp. An assistant created before it is on their phone starts outside that path, so the owner has two ways in and learns neither.

## What Changes
- No assistant is created until the admin assistant is linked to the owner's phone. The server enforces it for the dashboard, the API and the admin assistant's own tools; the first screen no longer offers another way.
- In WhatsApp, the admin assistant also asks which number will answer the customers, before it creates the assistant.
- That number still goes through Meta's Coexistence sign-up. The admin assistant sends a link that opens that step directly, and the dialog repeats the number to choose.
- Nothing changes for existing assistants, for an instance without a manager number, or for the HR product.

## Capabilities
### New Capabilities
- `admin-before-assistants`: the admin assistant comes before any other assistant.

## Impact
Assistant creation, the manager's setup questions (V7), one dashboard link, the first screen and the creation form.
