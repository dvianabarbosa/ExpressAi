---
title: Enable Appointment Reminders
description: Remind customers before a booking made in chat and optionally mirror it to Google Calendar.
---

**Appointment reminders** saves dated bookings made with the assistant and sends a reminder before the appointment, delivery, or visit.

## Before You Start

The automation must be available for your assistant and WhatsApp must be connected. Google Calendar is optional: connect it if you want bookings copied to your chosen calendar. This does not turn every existing Google Calendar event into a customer reminder.

## Steps

1. Open **Settings**, **Automations**, then **Appointment reminders**.
2. Select **Enabled** and set **Remind hours before**. Choose 1–168 hours; the default is 24.
3. Choose an approved **Reminder template** and verify **Template language**.
4. Fill **Template variables** in the template's order. Supported values include `{{name}}`, `{{summary}}`, and `{{when}}`, separated by commas.
5. Choose **Save Changes**.
6. Make a test booking in WhatsApp with a clear date and time. Check the assistant's confirmation and, if connected, the selected calendar.

## Result And Limits

An approved template allows reminders outside the customer's 24-hour window. Without one, reminders can only reach recently active customers. Paused conversations are skipped, and reminders are not sent for appointments that have already passed.

Turning the automation off stops pending sends while it is off. Vacation mode does not automatically suppress appointment reminders for existing bookings. Keep your business timezone and any reminder-specific timezone consistent.

## Next Steps

Compare [customer-requested reminders](/automations/daily-reminder/) and review [vacation mode](/automations/vacation-mode/).
