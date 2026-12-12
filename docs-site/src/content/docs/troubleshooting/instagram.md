---
title: Fix Instagram problems
description: Separate Instagram connection, direct-message and publishing failures.
---

First identify what failed: connecting the account, replying to a DM, generating artwork or publishing a saved post. These use different permissions and can fail independently.

## Connection and direct messages

Check the bot's connected Instagram account and use a supported professional account. Reconnect if access was revoked, the account changed or Meta requests fresh authorization. Grant the permissions requested for the features you intend to use; a visible profile alone does not prove messaging or publishing access works.

Test by sending a new DM from a different account. The assistant cannot look up a public handle and start an unsolicited conversation. Instagram's API can reply only in a conversation initiated by the other person, subject to Meta's messaging restrictions.

In a development or tester-only Meta setup, being listed as a tester is not always enough: the invited account must accept the invitation, and unapproved app access may still exclude ordinary customers. Ask support to verify app mode and permission approval if tests work only for selected accounts. Do not add customers as testers as a production workaround.

## Instagram Lab

If **Generate post** is unavailable, check the Lab's availability notice and monthly generation counter. Existing post publishing and new artwork generation are separate operations. If generation fails, use **Retry** when offered and wait for the result.

For publication failure, read **Instagram refused it:**, verify the connected account and publishing permissions, and save pending edits before retrying. Retouched exports must be JPEG, exactly 1080 by 1350 pixels and at most 8 MB. Check Instagram after an uncertain publish result before sending again.

See [Instagram connection](/getting-started/connect-instagram/) and [scheduling and publishing](/instagram-lab/schedule-and-publish/). Report the failing step, time, status and error, without access tokens or private DMs.
