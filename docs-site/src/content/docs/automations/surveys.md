---
title: Create A Customer Survey
description: Publish a WhatsApp survey that customers open directly from your chat.
---

**Customer survey** sends an in-chat WhatsApp form when a customer enters your chosen command. You create the questions in ExpressAi rather than building the form separately in Meta.

## Before You Start

Connect WhatsApp and make sure surveys are available for the assistant. To receive answers by email, configure a sending email integration and your notification email in **Settings**, **General**.

## Steps

1. Open **Settings**, **Automations**, then **Customer survey** and choose **+ New survey**.
2. Enter a name and a unique **Trigger command**, such as `/encuesta`.
3. Write the button label, optional header, and message that invites the customer to open the form.
4. Add questions, choose their types, and mark required questions. Put each choice on its own line.
5. Enable the survey and choose **Save & publish**. Confirm it is published.
6. Send the exact command from a test customer chat, complete the form, and check the conversation for the answers.

## Result And Limits

Use up to eight questions. Choice questions need 2–20 options, each up to 30 characters. An empty survey can be saved but is not published.

Customers receive a thank-you after submitting. Editing questions republishes the form; disabling keeps it for later, while deleting retires it. If the command menu looks stale, type the full command directly. Surveys are WhatsApp-only.

## Next Steps

Review responses in the [inbox](/conversations/inbox/) or explore other [automations](/automations/).
