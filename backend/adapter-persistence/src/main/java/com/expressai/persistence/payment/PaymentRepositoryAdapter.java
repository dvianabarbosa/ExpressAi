package com.expressai.persistence.payment;

import com.expressai.application.port.out.PaymentRepository;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.enums.PaymentStatus;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.PaymentId;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentRepositoryAdapter implements PaymentRepository {

  private final JpaPaymentRepository payments;

  public PaymentRepositoryAdapter(JpaPaymentRepository payments) {
    this.payments = payments;
  }

  @Override
  public Optional<Payment> findById(PaymentId id) {
    return payments.findById(id.value()).map(PaymentRepositoryAdapter::toDomain);
  }

  @Override
  public List<Payment> findByConversation(ConversationId conversationId) {
    return payments.findByConversationIdOrderByCreatedAtDesc(conversationId.value()).stream()
        .map(PaymentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Payment> findByOwner(UserId ownerId) {
    return payments.findByOwnerUserIdOrderByCreatedAtDesc(ownerId.value()).stream()
        .map(PaymentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Payment> findByBotId(BotId botId) {
    return payments.findByBotIdOrderByCreatedAtDesc(botId.value()).stream()
        .map(PaymentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public boolean existsByBotAssetId(BotAssetId botAssetId) {
    return payments.existsByBotAssetId(botAssetId.value());
  }

  @Override
  public List<Payment> findCompletedByDailyOrderPledgeId(DailyOrderPledgeId pledgeId) {
    return payments
        .findByDailyOrderPledgeIdAndStatus(pledgeId.value(), PaymentStatus.COMPLETED)
        .stream()
        .map(PaymentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public Payment save(Payment payment) {
    PaymentJpaEntity row =
        payments
            .findById(payment.id().value())
            .orElseGet(
                () ->
                    new PaymentJpaEntity(
                        payment.id().value(),
                        payment.botId().value(),
                        payment.botAssetId().map(BotAssetId::value).orElse(null),
                        payment.conversationId().value(),
                        payment.ownerUserId().value(),
                        payment.stripeAccountId().value(),
                        payment.status(),
                        payment.createdAt()));
    row.setStatus(payment.status());
    row.setStripeCheckoutSessionId(payment.stripeCheckoutSessionId().orElse(null));
    row.setStripeCheckoutUrl(payment.stripeCheckoutUrl().orElse(null));
    row.setStripePaymentIntentId(payment.stripePaymentIntentId().orElse(null));
    row.setAmountMinor(payment.amountMinor().orElse(null));
    row.setCurrency(payment.currency().orElse(null));
    row.setDailyOrderPledgeId(
        payment.dailyOrderPledgeId().map(DailyOrderPledgeId::value).orElse(null));
    row.setCompletedAt(payment.completedAt().orElse(null));
    payments.save(row);
    return payment;
  }

  private static Payment toDomain(PaymentJpaEntity row) {
    Payment payment = Payment.rehydrate(
        PaymentId.of(row.getId()),
        BotId.of(row.getBotId()),
        row.getBotAssetId() == null ? null : BotAssetId.of(row.getBotAssetId()),
        ConversationId.of(row.getConversationId()),
        UserId.of(row.getOwnerUserId()),
        StripeAccountId.of(row.getStripeAccountId()),
        row.getStripeCheckoutSessionId(),
        row.getStripeCheckoutUrl(),
        row.getStripePaymentIntentId(),
        row.getStatus(),
        row.getAmountMinor(),
        row.getCurrency(),
        row.getCreatedAt(),
        row.getCompletedAt());
    if (row.getDailyOrderPledgeId() != null) {
      payment.linkDailyOrderPledge(DailyOrderPledgeId.of(row.getDailyOrderPledgeId()));
    }
    return payment;
  }
}
