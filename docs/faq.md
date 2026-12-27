# Frequently asked questions

## What is ExpressAi?

ExpressAi is an AI assistant for local businesses. It can answer customer questions on WhatsApp, Instagram and the web, using business information such as services, prices and opening hours.

## Can I self-host ExpressAi?

Yes. The project is self-hostable under AGPL-3.0. Start with the self-hosting documentation in `docs/self-hosting/` and copy `.env.example` to your own environment file before adding real values.

## Which channels are supported?

The README lists WhatsApp, Instagram and web chat. Channel availability can depend on provider approval and the credentials you configure, so check the integrations documentation for the channel you plan to use.

## Where do secrets belong?

Keep API keys, tokens and database passwords in environment variables or a secret store. Do not commit a filled `.env` file, and remove secrets from logs before sharing them.

## How do I change what the assistant knows about my business?

Update the business profile and knowledge sources through the product settings, then test with a few common customer questions. Check prices, opening hours and booking rules after every change.

# Troubleshooting

## The app does not start locally

- Confirm Docker and Docker Compose are running if you use the Compose setup.
- Check that required values from `.env.example` are set in your local environment file.
- Read the first error in the service logs and note which service failed.
- Make sure the ports used by the frontend and backend are free.

## A channel does not reply

- Confirm the channel credentials are valid and the webhook address is reachable from the provider.
- Check whether the message reached ExpressAi in the logs before debugging the reply.
- Verify the business is active and the assistant is enabled for that channel.
- Do not share customer messages, phone numbers or tokens in a public issue.

## Answers use old business information

- Save the updated business information and wait for any indexing or sync step to finish.
- Ask the same question in a new conversation, as an old conversation may keep earlier context.
- Note the exact question and the expected answer when you report the problem.

## Still stuck

Search existing issues first. If you open a new issue, include the ExpressAi version or commit, how you run it, the channel involved, steps to reproduce, expected behaviour, actual behaviour and relevant logs with secrets and customer data removed.
