package com.expressai.application.port.in;

/**
 * Handles a webhook delivery from the SaaS-billing Stripe account (separate from the Connect
 * webhook). Activates / changes / cancels an account's plan based on {@code checkout.session.*} and
 * {@code customer.subscription.*} events.
 */
public interface HandleStripeSubscriptionWebhookUseCase {

  Outcome handle(String rawBody, String signatureHeader);

  enum Outcome {
    ACCEPTED,
    REJECTED
  }
}
