package com.expressai.application.port.out;

import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DailyOrderPledgeRepository {

  DailyOrderPledge save(DailyOrderPledge pledge);

  /** Lookup by id — used by the Stripe webhook to apply a completed prepayment to its pledge. */
  Optional<DailyOrderPledge> findById(DailyOrderPledgeId id);

  /** All pledges for a bot's delivery day. The settle job iterates these to notify each pledger
   *  whether the kitchen opened. */
  List<DailyOrderPledge> findByBotIdAndServiceDate(BotId botId, LocalDate serviceDate);

  /** The customer's existing pledge for a delivery day, if any. Used to UPDATE quantity on a
   *  re-tap rather than insert a duplicate (enforced by a unique constraint). */
  Optional<DailyOrderPledge> findByBotIdAndConversationIdAndServiceDate(
      BotId botId, ConversationId conversationId, LocalDate serviceDate);

  /** Total rations pledged for a bot's delivery day — the figure compared against the bot's
   *  {@code batchMinRations} to decide whether the kitchen opens. Returns 0 when none. */
  int sumRationsByBotIdAndServiceDate(BotId botId, LocalDate serviceDate);

  /** Total PAID rations for a bot's delivery day. Pay-first bots
   *  ({@code Bot#batchPrepayEnabled()}) count this — not the pledged sum — toward the kitchen
   *  minimum, since unpaid pledges are never delivered. Returns 0 when none. */
  int sumPaidRationsByBotIdAndServiceDate(BotId botId, LocalDate serviceDate);
}
