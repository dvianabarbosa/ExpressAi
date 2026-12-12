package com.expressai.application.service;

import com.expressai.application.port.in.GetVoiceOrderStatusUseCase;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.enums.PaymentStatus;
import com.expressai.domain.id.PaymentId;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Answers the voice agent's mid-call poll for whether a payment it just handed off (via {@code
 * PlaceVoiceOrderService}) has landed. Read-only: no order mutation, no refund, no cancellation
 * capability lives here — see {@link GetVoiceOrderStatusUseCase}'s class javadoc for why {@code
 * paid} is deliberately narrower than "terminal".
 *
 * <p>{@code paymentId} is untrusted input from the same process boundary as every other voice
 * endpoint: an id the agent typo'd or made up must fail loudly, not silently read back as "not
 * paid" — that would leave the agent quietly polling out its entire window for an order that was
 * never placed, instead of surfacing the mistake immediately.
 */
@Service
public final class GetVoiceOrderStatusService implements GetVoiceOrderStatusUseCase {

  private final PaymentRepository payments;

  public GetVoiceOrderStatusService(PaymentRepository payments) {
    this.payments = Objects.requireNonNull(payments, "payments");
  }

  @Override
  public VoiceOrderStatus status(String paymentId) {
    Payment payment = payments.findById(PaymentId.of(paymentId))
        .orElseThrow(() -> new IllegalArgumentException("unknown payment " + paymentId));
    return new VoiceOrderStatus(
        payment.id().value(), payment.status(), payment.status() == PaymentStatus.COMPLETED);
  }
}
