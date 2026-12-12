package com.expressai.application.service;

import com.expressai.application.port.in.SettleDailyBatchesUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyManualOrderRepository;
import com.expressai.application.port.out.DailyOrderBatchRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderBatch;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.entity.Message;
import com.expressai.domain.id.DailyOrderBatchId;
import com.expressai.domain.id.MessageId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Settles batch pre-orders at each bot's same-day order cutoff. For every bot with the feature on,
 *  once the cutoff has passed for a delivery day, it tallies the day's pledged rations, records a
 *  {@link DailyOrderBatch} tombstone with the open/closed verdict, and messages every pledger:
 *  confirmed if the kitchen opened, or "we didn't reach the minimum" if it didn't.
 *
 *  <p>The scheduler invokes {@link #run()} on a short tick (~15 min). A bot's day is settled when
 *  the cutoff has passed AND no tombstone exists yet for that day, making the job idempotent under
 *  restarts and tolerant of missed ticks. The settled day is the bot-local day whose cutoff most
 *  recently passed — today once the cutoff hour arrives, otherwise yesterday — so a backend that
 *  was down across the cutoff still settles the day on its next tick.
 *
 *  <p>Best-effort per pledger: a failed send is logged and marked, never blocking the rest. */
@Service
public final class SettleDailyBatchesService implements SettleDailyBatchesUseCase {

  private static final Logger log = System.getLogger(SettleDailyBatchesService.class.getName());

  private final BotRepository bots;
  private final DailyOrderPledgeRepository pledges;
  private final DailyManualOrderRepository manualOrders;
  private final DailyOrderBatchRepository batches;
  private final ConversationRepository conversations;
  private final ConversationMessenger messenger;
  private final IdGenerator ids;
  private final Clock clock;
  private final ZoneId defaultZone;

  public SettleDailyBatchesService(
      BotRepository bots,
      DailyOrderPledgeRepository pledges,
      DailyManualOrderRepository manualOrders,
      DailyOrderBatchRepository batches,
      ConversationRepository conversations,
      ConversationMessenger messenger,
      IdGenerator ids,
      Clock clock,
      ZoneId defaultZone) {
    this.bots = Objects.requireNonNull(bots);
    this.pledges = Objects.requireNonNull(pledges);
    this.manualOrders = Objects.requireNonNull(manualOrders);
    this.batches = Objects.requireNonNull(batches);
    this.conversations = Objects.requireNonNull(conversations);
    this.messenger = Objects.requireNonNull(messenger);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
    this.defaultZone = Objects.requireNonNull(defaultZone);
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    List<Bot> enabled = bots.findAllWithBatchPreorderEnabled();
    int settled = 0;
    int notified = 0;
    for (Bot bot : enabled) {
      if (bot.whatsappPhoneNumberId().isEmpty()) continue;
      // The cutoff is both the pledge day boundary and the settle moment. Without it there's no
      // defined time to close the kitchen, so the feature can't settle — skip (defensively).
      if (!bot.orderCutoffEnabled() || bot.orderCutoffHour().isEmpty()) continue;

      LocalDate settleDate = BatchServiceDates.settling(bot, now, defaultZone);

      if (batches.findByBotIdAndServiceDate(bot.id(), settleDate).isPresent()) continue;

      // Pay-first bots open the kitchen on PAID rations only — an unpaid pledge is never cooked.
      int total = (bot.batchPrepayEnabled()
              ? pledges.sumPaidRationsByBotIdAndServiceDate(bot.id(), settleDate)
              : pledges.sumRationsByBotIdAndServiceDate(bot.id(), settleDate))
          + manualOrders.sumRationsByBotIdAndServiceDate(bot.id(), settleDate);
      int min = bot.batchMinRations();
      boolean opened = total >= min;

      List<DailyOrderPledge> dayPledges = pledges.findByBotIdAndServiceDate(bot.id(), settleDate);

      // Pay-first day below the minimum WITH money already collected: the verdict is the owner's
      // (cook anyway and keep the money, or cancel and refund). Settle as pending — customers are
      // told NOTHING until the owner decides via the dashboard (DecideDailyBatch).
      if (bot.batchPrepayEnabled() && !opened
          && dayPledges.stream().anyMatch(p -> p.paidQuantity() > 0)) {
        batches.save(DailyOrderBatch.settlePendingDecision(
            DailyOrderBatchId.of(ids.newId()), bot.id(), settleDate, total, min, now));
        settled++;
        log.log(Level.INFO, "[batch-settle] bot=" + bot.id().value() + " date=" + settleDate
            + " missed minimum with paid orders (" + total + "/" + min
            + ") — awaiting owner decision");
        continue;
      }

      batches.save(DailyOrderBatch.settle(
          DailyOrderBatchId.of(ids.newId()), bot.id(), settleDate, total, min, opened, now));
      settled++;

      for (DailyOrderPledge pledge : dayPledges) {
        if (notifyPledger(bot, pledge, opened, total, min, now)) {
          notified++;
        }
      }
    }
    return new Result(enabled.size(), settled, notified);
  }

  private boolean notifyPledger(
      Bot bot, DailyOrderPledge pledge, boolean opened, int total, int min, Instant now) {
    Optional<Conversation> convoOpt = conversations.findById(pledge.conversationId());
    if (convoOpt.isEmpty()) return false;
    Conversation convo = convoOpt.get();
    if (convo.isBotPaused()) return false;

    String text = bot.batchPrepayEnabled()
        ? prepaySettleText(bot.language(), opened, total, min, pledge)
        : settleText(bot.language(), opened, total, min, pledge.quantity());
    Message persisted = convo.appendAssistantMessage(
        MessageId.of(ids.newId()), text, now, com.expressai.domain.enums.MessageOrigin.BULK);
    conversations.save(convo);

    String wamid;
    try {
      wamid = messenger.sendText(bot, convo, text);
    } catch (RuntimeException ex) {
      conversations.markMessageFailed(persisted.id(), failureText(ex));
      log.log(Level.WARNING,
          "[batch-settle] notify send failed convo=" + convo.id().value() + ": " + ex);
      return false;
    }
    if (wamid != null) {
      conversations.attachWabaMessageId(persisted.id(), wamid);
    }
    return true;
  }

  /** Settle message for pay-first bots. Three cases: paid + kitchen open → confirmed delivery;
   *  unpaid (fully or the unpaid remainder) + open → those rations are NOT delivered (no pay, no
   *  delivery); paid + kitchen closed → the kitchen isn't cooking, the payment will be refunded
   *  (refunds are an operator action in Stripe — the message sets the expectation). */
  private static String prepaySettleText(
      String language, boolean opened, int total, int min, DailyOrderPledge pledge) {
    boolean en = "en".equals(language);
    int paid = pledge.paidQuantity();
    String paidRations = en ? (paid == 1 ? "1 portion" : paid + " portions")
        : (paid == 1 ? "1 ración" : paid + " raciones");
    if (opened) {
      if (paid == 0) {
        return en
            ? "😔 The kitchen opened today (" + total + "/" + min + " paid portions), but your "
                + "order was never paid, so it will NOT be prepared or delivered. We only accept "
                + "Bizum paid in advance — pay the link next time and you're in!"
            : "😔 Hoy la cocina abrió (" + total + "/" + min + " raciones pagadas), pero tu pedido "
                + "no llegó a pagarse, así que NO se preparará ni se entregará. Solo aceptamos "
                + "Bizum por adelantado — ¡la próxima vez paga el enlace y listo!";
      }
      String unpaidNote = "";
      if (pledge.unpaidQuantity() > 0) {
        unpaidNote = en
            ? " (Only the paid portions are delivered — the other " + pledge.unpaidQuantity()
                + " you pledged were not paid and won't be prepared.)"
            : " (Solo se entregan las raciones pagadas — las otras " + pledge.unpaidQuantity()
                + " que apuntaste no se pagaron y no se prepararán.)";
      }
      return en
          ? "🎉 Kitchen confirmed for today! We reached " + total + "/" + min + " paid portions — "
              + "your paid order of " + paidRations + " is on its way. Thank you!" + unpaidNote
          : "🎉 ¡Cocina confirmada para hoy! Llegamos a " + total + "/" + min + " raciones "
              + "pagadas — tu pedido pagado de " + paidRations + " está en marcha. ¡Gracias!"
              + unpaidNote;
    }
    if (paid > 0) {
      return en
          ? "😔 We didn't reach today's minimum (" + total + "/" + min + " paid portions), so "
              + "we're not cooking today. Your Bizum payment for " + paidRations + " will be "
              + "refunded in full. Thanks for joining — hope to see you tomorrow!"
          : "😔 Hoy no llegamos al mínimo (" + total + "/" + min + " raciones pagadas), así que "
              + "no cocinamos. Te devolveremos íntegro tu pago por Bizum de " + paidRations
              + ". ¡Gracias por apuntarte, te esperamos mañana!";
    }
    return en
        ? "😔 We didn't reach today's minimum (" + total + "/" + min + " paid portions), so we're "
            + "not cooking today. Thanks for joining — hope to see you tomorrow!"
        : "😔 Hoy no llegamos al mínimo (" + total + "/" + min + " raciones pagadas), así que no "
            + "cocinamos hoy. ¡Gracias por apuntarte, te esperamos mañana!";
  }

  private static String settleText(String language, boolean opened, int total, int min, int qty) {
    boolean en = "en".equals(language);
    String rations = en ? (qty == 1 ? "1 portion" : qty + " portions")
        : (qty == 1 ? "1 ración" : qty + " raciones");
    if (opened) {
      return en
          ? "🎉 Kitchen confirmed for today! We reached " + total + "/" + min
              + " portions — your order of " + rations + " is on its way. Thank you!"
          : "🎉 ¡Cocina confirmada para hoy! Llegamos a " + total + "/" + min
              + " raciones — tu pedido de " + rations + " está en marcha. ¡Gracias!";
    }
    return en
        ? "😔 We didn't reach today's minimum (" + total + "/" + min + "), so we're not cooking "
            + "today and your order won't be prepared. Thanks for joining — hope to see you "
            + "tomorrow!"
        : "😔 Hoy no llegamos al mínimo (" + total + "/" + min + "), así que no cocinamos y tu "
            + "pedido no se preparará. ¡Gracias por apuntarte, te esperamos mañana!";
  }

  private static String failureText(RuntimeException ex) {
    String msg = ex.getMessage();
    if (msg == null || msg.isBlank()) {
      msg = ex.getClass().getSimpleName();
    }
    return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
  }
}
