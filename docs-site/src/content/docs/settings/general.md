---
title: General settings
description: Configure identity, reply permissions, timezone, daily limits, and notification recipients for one assistant.
---

Open your assistant, select **Settings**, then **General**. Have your preferred business timezone, notification address, and any test phone numbers ready. These settings belong to this assistant, not every bot in your account.

## Configure and save

1. Set **Bot name**, **Avatar**, and **Personality prompt**. Use instructions for behaviour, not as a substitute for connecting services.
2. Choose **Category** for the business use case. It affects which automations are offered, but does not automatically grant restricted features.
3. Set **Bot language** for system messages and **Timezone** for the business clock. A feature with its own timezone overrides this default. Choose your actual business location rather than relying on the default Madrid time.
4. Select **Reply mode**: **All** answers eligible incoming messages; **Whitelist** limits replies to self-chat and listed numbers; **Self-chat only** is not the same as granting a personal number owner-admin access. For reliable WhatsApp testing, whitelist a second phone in international format, starting with `+` and its country code.
5. Optionally set **Daily message limit per phone number**. Leave it empty for no per-number daily cap; this does not remove plan limits.
6. Set **Notification email** and any **Additional allowed recipients**, then select **Save Changes** and check for **Saved**.

Email notifications also require a connected [Email integration](/settings/integrations/). The recipient restriction applies to customer-triggered emails; owner-assistant emails follow their separate confirmation rules.

## Go back to an earlier prompt

Open **Earlier versions** under **Personality prompt** to see the texts it had before, with the date and whether you or the owner assistant replaced them. Select **Restore** to use one again; customers get it from their next message. The newest 50 are kept, and a restore can also be undone. You can also [ask the owner assistant](/owner-assistant/capabilities/) to change or undo the instructions.

## Check the result

Send a fresh test message after saving. Instagram needs **All** because it has no customer phone numbers to whitelist. Muted or paused contacts can still remain silent even with **All** selected.

[Business profile](/settings/business-profile/) fields share the save button. [Knowledge documents](/settings/knowledge/) and [Contacts](/settings/contacts/) save their own changes immediately. If replies still fail, use [the reply checklist](/troubleshooting/not-replying/).
