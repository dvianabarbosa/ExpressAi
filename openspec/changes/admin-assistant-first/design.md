# Design

## D1. The template
WhatsApp refuses free text to someone who has not written in 24 hours. `manager_welcome` must be approved on the WABA of every manager number. Until it is, the screen falls back to the message the owner sends (change `move-to-phone`). Meta may refuse templates for a whole WABA ("This WABA is not allowed to create or update templates"); the operator page shows its answer. An approval is trusted for five minutes, because the dashboard polls.

## D2. Whose phone it is
Anyone can type anyone's number. Nothing is linked by the send. Only the button on that message links, matched by receiver, sender and a random token that lives seven days and is stored as a hash. One live invitation for each account, five sends a day for each account and for each phone (one Meta refused is not counted, up to 20 tries an account), (the refusal works on every message sent, for 90 days) and none to a number that said "It wasn't me".

## D3. The code in the chat (decided 1 Jan 2027, replaces skipping the email)
The button proves who holds the phone, not whose account it is. Tapping "Sí, empezar" mails a ten-character code to the sign-in address, and the phone is linked when that phone types it in the chat. The code is bound to that phone, lives 15 minutes, is stored as a hash and is hashed apart from the codes the dashboard shows, which still need the link in the email. Five mails an hour for each phone; the button asks for another. The chat names the account by its first name, if that is one plain word, and by its masked address. An instance without platform mail links on the button alone.

## D4. No assistant yet
Today the manager only points an account without assistants to the dashboard. Fixed questions, the name, the customer number and what the business does, create a draft. The reply that says so also asks how the assistant should talk to customers, and is kept in the manager chat, which takes over: answers, then reminders, then tools, one at a time.

## D5. No free number
A waiting account sees that its contact is being prepared. The opt-in is kept and the message goes out when a number is assigned. Only the opt-in reserves a number: opening the screen does not.
