# Security policy

## Reporting a vulnerability

**Do not open a public issue, pull request or discussion for a security problem.**

Report it privately through GitHub: open the repository's **Security** tab and choose **Report a
vulnerability**. That opens a private advisory that only you and the maintainers can see.

Include what you found, the version or commit, the steps to reproduce it, and the impact you
expect. A working proof of concept helps but is not required. Do not include real customer data,
and do not access data that is not yours to test.

## What to expect

- We acknowledge your report within **3 working days**.
- We tell you whether we accept it as a vulnerability, and how severe we think it is, within
  **10 working days**.
- We keep you informed while we fix it, and aim to release a fix for a confirmed high-severity
  issue within **30 days**. Lower-severity issues are fixed in the normal release flow.
- We publish an advisory when the fix is out, and credit you if you want to be named.

Please give us a reasonable time to fix the problem before you disclose it. If a report has had no
reply from us after the times above, you may contact the maintainers again through the same
advisory, and you are free to disclose it after 90 days.

## Scope

In scope: the code in this repository (backend, web app, docs site, voice agent, deployment files)
at the latest release and on `main`.

Out of scope: vulnerabilities in third-party services we integrate with (report those to the
provider), the configuration of a particular deployment that you do not operate, social
engineering, and denial of service by sending large volumes of traffic.

## Running your own instance

If you self-host, you are the operator of that instance. Keep your secrets out of version control,
generate your own keys (see `docs/self-hosting/operating.md`), and keep the software up to date.
Report a vulnerability in the project through the channel above; report one in your own deployment
to yourself.
