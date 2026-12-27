package com.expressai.application.service;

import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.port.in.DeliverOwnerConversationAlertsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerConversationEventRepository;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.service.support.EmailReplyAlerts;
import com.expressai.application.service.support.OwnerConversationAlerts;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.OwnerConversationEvent;
import com.expressai.domain.entity.OwnerConversationEvent.Kind;
import com.expressai.domain.entity.OwnerConversationEvent.Outcome;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MessageId;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

/** Delivery worker for owner conversation alerts. Same discipline as
 *  {@link DetectEmailRepliesService#deliverOne}: pick the branch first, claim before send, and
 *  everything after a winning claim lives inside the try that yields FAILED. */
@Service
public class DeliverOwnerConversationAlertsService implements DeliverOwnerConversationAlertsUseCase {

  private static final Logger log =
      Logger.getLogger(DeliverOwnerConversationAlertsService.class.getName());
  static final Duration COALESCE_WINDOW = Duration.ofMinutes(3);
  static final Duration MAX_AGE = Duration.ofHours(24);
  private static final String APPROVED_STATUS = "APPROVED";

  private final OwnerConversationEventRepository events;
  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final OwnerThreadDelivery delivery;
  private final WhatsappTemplateGateway templates;
  private final IdGenerator ids;
  private final Clock clock;

  public DeliverOwnerConversationAlertsService(
      OwnerConversationEventRepository events,
      BotRepository bots,
      ConversationRepository conversations,
      OwnerThreadDelivery delivery,
      WhatsappTemplateGateway templates,
      IdGenerator ids,
      Clock clock) {
    this.events = Objects.requireNonNull(events, "events");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.delivery = Objects.requireNonNull(delivery);
    this.templates = Objects.requireNonNull(templates, "templates");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  private enum Branch { FREE_FORM, TEMPLATE, HELD }

  private enum DeliveryOutcome { SENT, HELD, FAILED, NOTHING }

  @Override
  public Result run() {
    Instant now = clock.now();
    int visited = 0;
    int sent = 0;
    int held = 0;
    int failed = 0;
    int expired = 0;
    for (BotId botId : events.botIdsWithPending()) {
      try {
        Bot bot = bots.findById(botId).orElse(null);
        if (bot == null) {
          continue;
        }
        List<OwnerConversationEvent> pending = new ArrayList<>(events.findPendingByBot(botId));
        expired += expireStale(pending, now);
        Optional<Conversation> thread =
            delivery.lines().live(bot);
        if (thread.isEmpty()) {
          continue; // nowhere to deliver; stale rows were just expired above, fresh ones wait for a thread
        }
        visited++;
        if (pending.isEmpty() || !due(pending, now)) {
          continue;
        }
        Branch branch = delivery.reachable(bot, thread.get(), now)
            ? Branch.FREE_FORM
            : templateApproved(bot, thread.get()) ? Branch.TEMPLATE : Branch.HELD;
        switch (deliver(bot, thread.get(), pending, branch, now)) {
          case SENT -> sent++;
          case HELD -> held++;
          case FAILED -> failed++;
          case NOTHING -> { }
        }
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[owner-alerts] bot " + botId.value() + " failed", ex);
      }
    }
    return new Result(visited, sent, held, failed, expired);
  }

  @Override
  public void flush(Bot bot, Conversation ownerThread, Instant now) {
    try {
      List<OwnerConversationEvent> pending =
          new ArrayList<>(events.findPendingByBot(bot.id()));
      expireStale(pending, now);
      if (pending.isEmpty()) {
        return;
      }
      deliver(bot, ownerThread, pending, Branch.FREE_FORM, now);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-alerts] flush failed bot=" + bot.id().value(), ex);
    }
  }

  /** Claims and marks EXPIRED every row older than {@link #MAX_AGE}, removing it from
   *  {@code pending}. Returns how many were expired by THIS caller. */
  private int expireStale(List<OwnerConversationEvent> pending, Instant now) {
    Instant cutoff = now.minus(MAX_AGE);
    List<String> claimed = new ArrayList<>();
    pending.removeIf(e -> {
      if (!e.occurredAt().isBefore(cutoff)) {
        return false;
      }
      if (events.tryClaim(e.id(), now)) {
        claimed.add(e.id());
      }
      return true;
    });
    if (!claimed.isEmpty()) {
      events.setOutcome(claimed, Outcome.EXPIRED);
    }
    return claimed.size();
  }

  /** A handoff goes on the next tick; anything else waits until the oldest pending row is at
   *  least {@link #COALESCE_WINDOW} old so a busy quarter-hour becomes one message. */
  private static boolean due(List<OwnerConversationEvent> pending, Instant now) {
    boolean handoff = pending.stream().anyMatch(e -> e.kind() == Kind.HANDOFF);
    Instant oldest = pending.get(0).occurredAt();
    return handoff || !oldest.isAfter(now.minus(COALESCE_WINDOW));
  }

  private DeliveryOutcome deliver(Bot bot, Conversation thread,
      List<OwnerConversationEvent> pending, Branch branch, Instant now) {
    if (branch == Branch.HELD || !delivery.lines().bound(bot, thread)) {
      return DeliveryOutcome.HELD;
    }
    List<OwnerConversationEvent> claimed = new ArrayList<>();
    for (OwnerConversationEvent e : pending) {
      if (events.tryClaim(e.id(), now)) {
        claimed.add(e);
      }
    }
    if (claimed.isEmpty()) {
      return DeliveryOutcome.NOTHING; // the other caller (tick vs flush) is delivering these
    }
    List<String> ids = claimed.stream().map(OwnerConversationEvent::id).toList();
    try {
      String text = OwnerConversationAlerts.digest(bot, claimed, now, thread.isManager());
      Message persisted = thread.appendAssistantMessage(MessageId.of(this.ids.newId()), text, now, MessageOrigin.PROACTIVE);
      conversations.saveOwnerPost(thread);
      String wamid = branch == Branch.FREE_FORM
          ? delivery.send(bot, thread, text)
          : delivery.send(bot, thread, text,
              new TemplateMessage(OwnerConversationAlerts.TEMPLATE_NAME, templateLanguage(bot),
                  List.of(), OwnerConversationAlerts.templateParams(claimed)));
      if (wamid != null) {
        conversations.attachWabaMessageId(persisted.id(), wamid);
      }
      events.setOutcome(ids, Outcome.SENT);
      return DeliveryOutcome.SENT;
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-alerts] digest send failed bot=" + bot.id().value(), ex);
      events.setOutcome(ids, Outcome.FAILED);
      return DeliveryOutcome.FAILED;
    }
  }

  private boolean templateApproved(Bot bot, Conversation thread) {
    Optional<String> wabaId = delivery.lines().waba(bot, thread);
    if (wabaId.isEmpty()) {
      return false;
    }
    String language = templateLanguage(bot);
    return templates.listTemplates(wabaId.get()).stream().anyMatch(t ->
        OwnerConversationAlerts.TEMPLATE_NAME.equals(t.name())
            && OwnerThreadDelivery.fits(thread, t, 3)
            && language.equals(t.language())
            && APPROVED_STATUS.equals(t.status()));
  }

  private static String templateLanguage(Bot bot) {
    return EmailReplyAlerts.isEnglish(bot) ? "en" : "es";
  }
}
