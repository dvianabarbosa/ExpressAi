package com.expressai.application.port.out;

import com.expressai.domain.entity.ReferralDiscount;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Optional;

public interface ReferralDiscountRepository {

  ReferralDiscount save(ReferralDiscount discount);

  /** How many discounts of a given reason a conversation has accrued since {@code since} — used to
   *  cap how many referrer rewards one customer can earn per rolling window. */
  int countByConversationIdAndReasonSince(
      ConversationId conversationId, ReferralDiscount.Reason reason, Instant since);

  /** The conversation's outstanding (PENDING) discount, if any. At most one exists per
   *  conversation (enforced by a partial unique index). Read when quoting an order so the bot can
   *  communicate the discounted total, and when the order is finalised so it can be marked
   *  APPLIED. */
  Optional<ReferralDiscount> findPendingByConversationId(ConversationId conversationId);
}
