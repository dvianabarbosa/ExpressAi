package com.expressai.application.port.out;

import com.expressai.domain.entity.Payment;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.PaymentId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Optional;

/**
 * Persistence port for Stripe payment attempts. Lookups are driven by the webhook handler
 * (by {@link PaymentId}, which doubles as Stripe's {@code client_reference_id}) and by the
 * dashboard (most-recent per conversation/owner).
 */
public interface PaymentRepository {

  Optional<Payment> findById(PaymentId id);

  /** Returns the most recent payments for a conversation, newest first. */
  List<Payment> findByConversation(ConversationId conversationId);

  /** All payments owned by the user across their bots, newest first. */
  List<Payment> findByOwner(UserId ownerId);

  /** All payments minted by one bot, newest first (public API "orders" resource). */
  List<Payment> findByBotId(BotId botId);

  /** COMPLETED prepayments bound to a batch pledge — what a cancelled pay-first day refunds.
   *  A pledge can hold several completed payments (top-ups), so this is a list. */
  List<Payment> findCompletedByDailyOrderPledgeId(DailyOrderPledgeId pledgeId);

  /** Whether any payment row (in any status) references this asset. Used to block deletion of a
   *  PAYMENT asset that has history — the V11 FK is {@code ON DELETE RESTRICT} so the DB would
   *  refuse anyway; checking here lets the service surface a friendly 409. */
  boolean existsByBotAssetId(BotAssetId botAssetId);

  Payment save(Payment payment);
}
