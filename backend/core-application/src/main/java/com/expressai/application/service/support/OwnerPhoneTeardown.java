package com.expressai.application.service.support;

import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.ConversationKind;
import java.time.Instant;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;

/** Ends what a linked phone left running, before that phone is unlinked or replaced. The thread
 *  keeps its sticky kind, which metrics and customer sends rely on. Without a transaction, every
 *  step is idempotent and the caller changes the phone last, so an interruption can be retried. */
@Component
public class OwnerPhoneTeardown {

  private static final Logger log = Logger.getLogger(OwnerPhoneTeardown.class.getName());

  private final ConversationRepository conversations;
  private final OneShotReminderRepository reminders;
  private final ProposalDecisions decisions;
  private final OwnerTaskRepository tasks;

  public OwnerPhoneTeardown(ConversationRepository conversations,
      OneShotReminderRepository reminders, ProposalDecisions decisions, OwnerTaskRepository tasks) {
    this.conversations = Objects.requireNonNull(conversations);
    this.reminders = Objects.requireNonNull(reminders);
    this.decisions = Objects.requireNonNull(decisions);
    this.tasks = Objects.requireNonNull(tasks);
  }

  public void run(Bot bot, Instant now) {
    for (Conversation thread
        : conversations.findAllByBotIdAndKind(bot.id(), ConversationKind.OWNER_ADMIN)) {
      if (thread.channel() != ConversationChannel.WHATSAPP) continue;
      end(bot, thread, now);
    }
  }

  public void manager(Bot bot, String phone, Instant now) {
    conversations.findByBotIdAndJid(bot.id(), WhatsappJid.ofManager(phone))
        .filter(c -> c.isManager() && c.isOwnerAdmin() && c.botId().equals(bot.id())
            && c.jid().equals(WhatsappJid.ofManager(phone)))
        .ifPresent(c -> {
          conversations.clearManagerMemory(c.id());
          end(bot, c, now);
          for (var held : tasks.findUndeliveredByConversation(c.id())) {
            tasks.claimForDelivery(held.id(), now);
          }
        });
  }

  private void end(Bot bot, Conversation thread, Instant now) {
    // The reminder sender follows the sticky kind and would still write to this number.
    reminders.deletePendingByConversation(thread.id());
    // One targeted update: the customer persona must not replay the admin transcript, and a
    // full-row save could overwrite an owner turn still in progress.
    conversations.checkpointAndMarkRead(thread.id(), now);
    decisions.declineWhatsapp(bot, thread, now);
    try {
      tasks.findActiveByConversation(thread.id()).ifPresent(task -> {
        task.cancel(now);
        tasks.save(task);
      });
    } catch (RuntimeException ex) {
      if (thread.isManager()) throw ex;
      log.log(Level.WARNING, "[admin-link] background task cancel failed bot="
          + bot.id().value() + ", continuing the teardown", ex);
    }
  }
}
