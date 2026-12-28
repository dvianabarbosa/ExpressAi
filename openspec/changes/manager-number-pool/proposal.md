# Proposal

## Why
Every account writes to the one manager number of the instance. When that number is also open in a phone app, whoever holds the phone reads every owner's
chat. Operators want each customer to have a manager number of their own that no phone app shows, supplied by the operator, with nothing to set up in Meta.

## What Changes
- The operator keeps a list of manager numbers and gives each account one. By default a number serves one account; the operator can raise that.
- A new account gets a free number by itself. When none is free it waits, and the operator is told.
- A number that is open in the WhatsApp Business app cannot be added to the list.
- The number in the settings keeps working. When it is shared with an assistant, it serves only the account that owns that assistant.

Not in this change: buying numbers, setting their name or picture in Meta, several numbers for one account.

## Capabilities
### New Capabilities
- `manager-number-pool`: the list, giving numbers to accounts, and what an account without one sees.

## Impact
Manager linking, routing and delivery, connect paths, an operator page, the account page, database migration V5, operator docs.
