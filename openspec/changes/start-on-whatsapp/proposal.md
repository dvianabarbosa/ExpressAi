# Proposal

## Why
A new owner has to ask for access, register and sign in before the admin assistant can write to them. Most never use the website afterwards. They can start from the landing page with only a phone.

## What Changes
- The landing page asks for a phone. The free manager number writes to it with its own approved template (`manager_start`).
- After "Sí, empezar" the chat asks for an email, mails a code there, and takes the code in the same chat.
- The code creates the account (or finds the one with that address), gives it that number and links the phone. The setup questions follow as before.
- An account opened this way can sign in on the website without an invitation, with Google or a password chosen from "forgot password".
- Without a free number, or before Meta approves the template, visitors wait in order and the operator gets an email.

## Capabilities
### New Capabilities
- `start-on-whatsapp`: signing up from the landing page entirely in WhatsApp.

## Impact
One public form, one internal endpoint, one table (V9), one more Meta template for each manager WhatsApp account. Sign-up is no longer by invitation only where this is offered.
