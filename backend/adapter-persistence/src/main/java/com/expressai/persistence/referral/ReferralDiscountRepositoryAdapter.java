package com.expressai.persistence.referral;

import com.expressai.application.port.out.ReferralDiscountRepository;
import com.expressai.domain.entity.ReferralDiscount;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.ReferralDiscountId;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class ReferralDiscountRepositoryAdapter implements ReferralDiscountRepository {

  private final JpaReferralDiscountRepository jpa;

  public ReferralDiscountRepositoryAdapter(JpaReferralDiscountRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public ReferralDiscount save(ReferralDiscount discount) {
    ReferralDiscountJpaEntity row = jpa.findById(discount.id().value())
        .orElseGet(() -> new ReferralDiscountJpaEntity(
            discount.id().value(),
            discount.botId().value(),
            discount.conversationId().value(),
            discount.percentOff(),
            discount.reason().name(),
            discount.code(),
            discount.status().name(),
            discount.createdAt(),
            discount.appliedAt().orElse(null)));
    row.setStatus(discount.status().name());
    row.setAppliedAt(discount.appliedAt().orElse(null));
    row.setCustomerNotifiedAt(discount.customerNotifiedAt().orElse(null));
    jpa.save(row);
    return discount;
  }

  @Override
  public int countByConversationIdAndReasonSince(
      ConversationId conversationId, ReferralDiscount.Reason reason, Instant since) {
    return jpa.countByConversationIdAndReasonAndCreatedAtGreaterThanEqual(
        conversationId.value(), reason.name(), since);
  }

  @Override
  public Optional<ReferralDiscount> findPendingByConversationId(ConversationId conversationId) {
    return jpa
        .findByConversationIdAndStatus(
            conversationId.value(), ReferralDiscount.Status.PENDING.name())
        .map(ReferralDiscountRepositoryAdapter::toDomain);
  }

  private static ReferralDiscount toDomain(ReferralDiscountJpaEntity row) {
    ReferralDiscount discount = ReferralDiscount.rehydrate(
        ReferralDiscountId.of(row.getId()),
        BotId.of(row.getBotId()),
        ConversationId.of(row.getConversationId()),
        row.getPercentOff(),
        ReferralDiscount.Reason.valueOf(row.getReason()),
        row.getCode(),
        ReferralDiscount.Status.valueOf(row.getStatus()),
        row.getCreatedAt(),
        row.getAppliedAt());
    if (row.getCustomerNotifiedAt() != null) {
      discount.markCustomerNotified(row.getCustomerNotifiedAt());
    }
    return discount;
  }
}
