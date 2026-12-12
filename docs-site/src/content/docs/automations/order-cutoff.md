---
title: Set A Same-Day Order Cutoff
description: Stop promising same-day delivery after your business's daily order deadline.
---

**Same-day order cutoff** tells the assistant when it must offer a later delivery day instead of promising delivery today.

## Before You Start

This automation must be available for your food-ordering assistant. Decide your last acceptable order time and check your business timezone. Configure operating hours too if you do not deliver every day.

## Steps

1. Open **Settings**, **Automations**, then **Same-day order cutoff**.
2. Select **Enabled**.
3. Enter **Cutoff hour** from 0 to 23 and **Cutoff minute** from 0 to 59. For noon, use 12 and 0.
4. Check **Timezone**, for example `Europe/Madrid`, and choose **Save Changes**.
5. Test a request for delivery today after the cutoff. Also test a closed day if you use an opening schedule.

## Result And Limits

After the deadline, the assistant offers the next available day rather than same-day fulfilment. The rule guides conversations on WhatsApp and Instagram; it does not turn messaging off.

The cutoff is not your closing time and does not cancel already agreed orders. Keep catalog availability and your written business instructions consistent with it. If the proposed day is wrong, check the timezone and operating days together rather than changing only the hour.

## Next Steps

Set [operating hours](/automations/operating-hours/) or use [vacation mode](/automations/vacation-mode/) for a multi-day closure.
