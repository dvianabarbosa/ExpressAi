# Design

## D1. Numbers
V5 extends `manager_numbers` with capacity (default 1), enabled and origin (settings or list), and adds one assignment per account (`user_id` primary key, phone
id). V1 to V4 are live and never edited. The settings number keeps its row and stays configured by settings only.

## D2. Which number serves an account
One place answers it, by account: its assigned number; else the settings number, if that one is not shared (it serves everyone) or if the account owns the
sharing assistant; else none. Linking, status, codes, confirmation, delivery and routing all use that answer. A message is resolved by the number it arrived
on AND its sender; a link made on one number never authorizes a message on another. Everything sent to an owner leaves from their own link's number.

## D3. Giving numbers
Opening the account page, or creating the first assistant, assigns the free number added first, under a lock that respects capacity. Never moved
automatically. With no free number the account waits and the operator gets one email per waiting account. Adding a number serves the account the operator names, or the waiting accounts, oldest first.

## D4. Adding a number
Operator only, with the check `/api/admin/**` already uses. The operator gives the WABA id and phone number id. Meta must confirm that the number is on that
WABA, and that it is not on the WhatsApp Business app; an unknown answer refuses. If the number is not registered on the API yet, the operator types a new
six-digit PIN, which is sent to Meta and never stored, logged or returned. The app is subscribed to the WABA. A number used by an assistant is refused, and
no assistant can connect a listed number, also when both happen at once.

## D5. Taking a number back
Unassigning unlinks the phone through the normal teardown. A listed number can be removed only when no account has it. Its history protection remains.

## D6. Accounts linked to a number that no longer serves them
Their next message there is kept private, unlinks them and gets one fixed answer pointing to the account page. It is never passed to the sharing assistant.

## D7. What owners see
With a number: the existing card, showing that number. While waiting: a card saying their number is being prepared; per-assistant linking stays available
meanwhile. Existing per-assistant links are untouched.
