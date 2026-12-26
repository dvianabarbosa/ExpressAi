# API usage notes

Practical notes for integrations that call ExpressAi from another service.

## Keys and secrets

Keep API keys in environment variables or a secret manager, never in source code or browser bundles. Use separate keys for development and production so one can be revoked without stopping the other.

## Retries and rate limits

Retry only requests that are safe to repeat, and wait longer between attempts. If the API returns a rate limit response, respect its retry guidance instead of sending a burst of new requests.

## Privacy

Send only the text or audio needed for the request. Remove names, account numbers, and other personal details where they are not needed, and do not log full request bodies in production.

## Reporting problems

Include the time, endpoint, status code, and a request identifier if one was returned. Do not include the API key or private user content.
