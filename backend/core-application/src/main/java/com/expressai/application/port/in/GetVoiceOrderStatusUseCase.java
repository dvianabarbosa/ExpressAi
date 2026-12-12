package com.expressai.application.port.in;

import com.expressai.domain.enums.PaymentStatus;

/**
 * Lets the voice agent poll, while the customer is still on the line, whether the payment it
 * handed off via {@link PlaceVoiceOrderUseCase} has landed.
 *
 * <p>{@link VoiceOrderStatus#paid()} is deliberately narrower than "terminal": it is {@code true}
 * only for {@link PaymentStatus#COMPLETED}. {@link PaymentStatus#REFUNDED} is terminal too, but a
 * refund can follow a completion (e.g. a cancelled pay-first batch day) — reporting it as paid
 * would let the agent cheerfully confirm an order out loud to a customer whose money had just been
 * returned. Every other non-{@code COMPLETED} status — {@code PENDING}, {@code FAILED}, {@code
 * EXPIRED} — is "not paid" for the same reason every ambiguous state resolves to "not paid, not
 * confirmed" everywhere else in voice ordering.
 */
public interface GetVoiceOrderStatusUseCase {

  VoiceOrderStatus status(String paymentId);

  /** @param paymentId  echoed back unchanged, the same id the agent polls with
   *  @param status     the payment's actual lifecycle state, for callers that need more than the
   *                     yes/no {@code paid} flag (e.g. logging, a future "still pending" prompt)
   *  @param paid       {@code true} only when {@code status == COMPLETED} — see the interface
   *                     javadoc for why this is not simply {@code status.isTerminal()} */
  record VoiceOrderStatus(String paymentId, PaymentStatus status, boolean paid) {}
}
