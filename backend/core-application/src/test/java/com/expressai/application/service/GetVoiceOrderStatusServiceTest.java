package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.PaymentRepository;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.enums.PaymentStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.PaymentId;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The agent polls this mid-call, still on the line with the customer, to learn whether a
 *  payment it just handed off (via {@code /checkout}) has landed. {@code paid} is deliberately
 *  narrower than "terminal" — see {@link GetVoiceOrderStatusService}'s class javadoc. */
@ExtendWith(MockitoExtension.class)
class GetVoiceOrderStatusServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-06T12:00:00Z");

  @Mock private PaymentRepository payments;

  private static Payment paymentWith(PaymentStatus status) {
    return Payment.rehydrate(
        PaymentId.of("pay-1"),
        BotId.of("bot-1"),
        null,
        ConversationId.of("conv-1"),
        UserId.of("u-1"),
        StripeAccountId.of("acct_1"),
        "cs_1",
        "https://checkout.stripe.com/c/pay/test",
        "pi_1",
        status,
        1200L,
        "EUR",
        NOW,
        status == PaymentStatus.PENDING ? null : NOW);
  }

  private GetVoiceOrderStatusService service(PaymentStatus status) {
    when(payments.findById(PaymentId.of("pay-1"))).thenReturn(Optional.of(paymentWith(status)));
    return new GetVoiceOrderStatusService(payments);
  }

  private GetVoiceOrderStatusService serviceWithNoPayment() {
    when(payments.findById(PaymentId.of("nope"))).thenReturn(Optional.empty());
    return new GetVoiceOrderStatusService(payments);
  }

  @Test
  void a_completed_payment_reports_paid() {
    var status = service(PaymentStatus.COMPLETED).status("pay-1");
    assertThat(status.status()).isEqualTo(PaymentStatus.COMPLETED);
    assertThat(status.paid()).isTrue();
  }

  @Test
  void a_pending_payment_is_not_paid() {
    assertThat(service(PaymentStatus.PENDING).status("pay-1").paid()).isFalse();
  }

  @Test
  void a_refunded_or_failed_payment_is_not_paid() {
    assertThat(service(PaymentStatus.REFUNDED).status("pay-1").paid()).isFalse();
    assertThat(service(PaymentStatus.FAILED).status("pay-1").paid()).isFalse();
    assertThat(service(PaymentStatus.EXPIRED).status("pay-1").paid()).isFalse();
  }

  @Test
  void an_unknown_payment_is_rejected_rather_than_reported_unpaid() {
    assertThatThrownBy(() -> serviceWithNoPayment().status("nope"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
