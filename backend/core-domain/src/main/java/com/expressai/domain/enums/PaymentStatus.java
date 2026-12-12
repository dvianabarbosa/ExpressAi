package com.expressai.domain.enums;

/**
 * Lifecycle of a Stripe checkout attempt, mirroring the {@code payments.status} CHECK constraint
 * in V11.
 *
 * <ul>
 *   <li>{@link #PENDING} — link minted and sent to the user; Stripe has not reported back.
 *   <li>{@link #COMPLETED} — {@code checkout.session.completed} received; the bot has (or will
 *       imminently) deliver the success message.
 *   <li>{@link #FAILED} — Stripe reported a terminal failure (e.g. charge declined).
 *   <li>{@link #EXPIRED} — checkout session expired without a completed payment.
 *   <li>{@link #REFUNDED} — a completed payment was returned to the customer in full (e.g. a
 *       pay-first batch day the owner cancelled for not reaching the minimum).
 * </ul>
 */
public enum PaymentStatus {
  PENDING,
  COMPLETED,
  FAILED,
  EXPIRED,
  REFUNDED;

  public boolean isTerminal() {
    return this != PENDING;
  }
}
