---
title: WhatsApp message templates
description: Create and review Meta-approved templates for announcements and messages outside the service window.
---

A template is a message format reviewed by Meta. WhatsApp requires an approved template to message a customer outside the 24-hour window after their last message. Approval does not replace consent to receive marketing, and template delivery may incur Meta charges.

## Prepare and submit

1. [Connect WhatsApp](/getting-started/connect-whatsapp/) and open **Settings**, then **Templates**. Confirm the WhatsApp Business Account shown belongs to this assistant. If the account is missing or wrong, resolve the connection before creating templates.
2. In **Create a template**, enter a name using lowercase letters, digits, and underscores. Choose the appropriate category and language.
3. Write the body. Use numbered variables such as `{{1}}` and `{{2}}` only where sending will supply a value, and provide the requested example values for Meta's review.
4. Add an optional text or image header, footer, and quick-reply buttons. The form supports up to three buttons, each at most 25 characters. Include an unsubscribe button for marketing.
5. Submit the form and check the list. Use **Refresh** to retrieve the latest review status rather than assuming submission means approval.

## One-time-code templates

Choose the **Authentication** category to send login or verification codes from your own software. WhatsApp writes the message itself ("*code* is your verification code…"), so the form asks only for:

- **Code validity (minutes, 1–90)**, shown to the recipient as an expiry note.
- **Copy-code button label**, up to 25 characters; leave it empty for WhatsApp's default.
- **Add the security recommendation**, which appends WhatsApp's "don't share this code" line.

These templates are sent through the [template-message API](/developers/rest-api/), not from announcements. Editing an Authentication template from the dashboard is not supported yet: create a new one with a different name instead.

## Review and use

Pending templates must wait for Meta's decision. Rejected templates need correction; review the displayed reason where available. Once approved, select the template in the relevant announcement or automation and supply its variables. Creating it does not schedule or send a campaign.

You can edit an existing template, but its name and language cannot change. Saving sends the edit for review; the current approved version continues to be used until the edit is approved. Deleting a template can break automations that still reference it, so update those selections first.

Test on an opted-in recipient before a wider send. Continue with [announcements](/announcements/send/), [scheduled announcements](/announcements/scheduled/), and [marketing opt-out](/conversations/marketing-opt-out/).
