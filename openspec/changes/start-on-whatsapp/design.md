# Design

- **No account before the code.** The phone answering proves the phone, the mailed code proves the address. Typing a stranger's phone or address creates nothing.
- **The number is not held.** Several visitors may be written to from the same free number. The first to type their code gets it. The others keep their account and are written to from their own number, through the account invitation, when one is free.
- **The queue** is served one visitor an hour for each free number, oldest first.
- **Limits.** Five sends a day for each phone, shared with account invitations. 50 a day for the whole site, 50 waiting. Five starts an hour for each visitor address, which can be forged and is only a brake. Ten code emails a day for each address. Within an hour the same phone is not written to again. "No he sido yo" blocks the phone for good.
- **The page tells nothing.** A linked, blocked or already invited phone gets the same answer as a new one.
- **Another bot on the line** gets three answers before the button is pressed and thirty in all.
- **The website password** comes from "forgot password", never from registering: a stranger could register the address first and wait for the owner to confirm it.
- **An account with a phone or an assistant** is not linked from here. It uses the dashboard.
- **Sends** are booked in `manager_invitation_sends` under the negated start id, so budget, refusals and "No he sido yo" have one implementation.
- A start is deleted when it ends, after seven days, or after 30 days of waiting.
