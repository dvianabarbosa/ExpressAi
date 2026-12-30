# Design

## D1. The template
WhatsApp refuses free text to someone who has not written in 24 hours. `manager_welcome` must be approved on the WABA of every manager number. Until it is, the screen falls back to the message the owner sends (change `move-to-phone`). Meta may refuse templates for a whole WABA ("This WABA is not allowed to create or update templates"); the operator page shows its answer. An approval is trusted for five minutes, because the dashboard polls.

## D2. Whose phone it is
Anyone can type anyone's number. Nothing is linked by the send. Only the button on that message links, matched by receiver, sender and a random token that lives seven days and is stored as a hash. One live invitation for each account, three sends a day for each account, two a day for each phone, (the refusal works on every message sent, for 90 days) and none to a number that said "It wasn't me".

## D3. Email confirmation (decided 30 Dec 2026)
Skip it, for the button and for the code the owner sends, for the first link of an account that has no assistant, since there is no customer data to protect and the signed-in owner and the phone have both acted. Keep it for replacing a phone and for accounts with assistants. The email notice of a new link always goes out.

## D4. No assistant yet
Today the manager only points an account without assistants to the dashboard. Two fixed questions, the name and what the business does, create a draft; the existing manager chat takes over from there.

## D5. No free number
A waiting account sees that its contact is being prepared. The opt-in is kept and the message goes out when a number is assigned. Only the opt-in reserves a number: opening the screen does not.
