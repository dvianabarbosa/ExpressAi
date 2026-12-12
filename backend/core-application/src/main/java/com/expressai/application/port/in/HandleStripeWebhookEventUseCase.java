package com.expressai.application.port.in;

/**
 * Drains one inbound Stripe webhook delivery: verifies the signature, dedupes against prior
 * deliveries, dispatches to the appropriate handler. The controller passes the raw body verbatim
 * (no parsing) so signature verification works against the exact bytes Stripe signed.
 */
public interface HandleStripeWebhookEventUseCase {

  Outcome handle(String rawBody, String signatureHeader);

  enum Outcome {
    /** Signature passed and the event was processed (or skipped because we'd already seen it). */
    ACCEPTED,
    /** Signature verification failed or the body was malformed — controller returns 4xx. */
    REJECTED
  }
}
