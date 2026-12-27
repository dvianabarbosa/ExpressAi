package com.expressai.application.service;

import static com.expressai.application.service.support.ManagerText.language;
import static com.expressai.application.service.support.ManagerText.say;

import com.expressai.application.port.in.AssistantProposalUseCase;
import com.expressai.application.port.in.IngestIncomingWhatsappMessageUseCase.IngestCommand;
import com.expressai.application.port.in.ManagerMessagesUseCase;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerLinks.Link;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WebChatRepository;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.ManagerPicker;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.service.support.OwnerProposalButtons;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** The shared number has no customer path. Resolve the sender before interpreting any payload. */
@Service
public class ManagerMessagesService implements ManagerMessagesUseCase {
  private static final Logger log = Logger.getLogger(ManagerMessagesService.class.getName());
  private final ManagerNumber number;
  private final ProcessedMessageStore processed;
  private final ManagerLinks links;
  private final ManagerLinkService handshake;
  private final ManagerPicker picker;
  private final OwnerThreadDelivery delivery;
  private final OwnerLines lines;
  private final AssistantProposalRepository proposals;
  private final AssistantProposalUseCase decisions;
  private final IngestIncomingWhatsappMessageService ingest;
  private final WebChatRepository chats;
  private final Clock clock;
  private final String base;

  public ManagerMessagesService(ManagerNumber number, ProcessedMessageStore processed,
      ManagerLinks links, ManagerLinkService handshake, ManagerPicker picker,
      OwnerThreadDelivery delivery, AssistantProposalRepository proposals,
      AssistantProposalUseCase decisions, IngestIncomingWhatsappMessageService ingest,
      WebChatRepository chats, Clock clock, @Value("${expressai.app.base-url}") String base) {
    this.number = number;
    this.processed = processed;
    this.links = links;
    this.handshake = handshake;
    this.picker = picker;
    this.delivery = delivery;
    this.lines = delivery.lines();
    this.proposals = proposals;
    this.decisions = decisions;
    this.ingest = ingest;
    this.chats = chats;
    this.clock = clock;
    this.base = base;
  }

  @Override public boolean matches(String phoneNumberId) {
    return number.matches(phoneNumberId);
  }

  @Override public boolean shared() {
    return number.shared();
  }

  @Override public boolean manages(String phoneNumberId, String phone) {
    return matches(phoneNumberId) && phone != null && links.byPhone(phone).isPresent();
  }

  @Override public boolean receive(Incoming message) {
    if (!number.available()) return true;
    String phone = message.phone();
    if (message.id() == null || message.id().isBlank() || phone == null
        || !phone.matches("[1-9][0-9]{1,14}") || phone.equals(number.number())) {
      return !number.shared();
    }
    Instant now = clock.now();
    Link link = links.byPhone(phone).filter(l -> phone.equals(l.phone())).orElse(null);
    if (link == null) {
      // A list left over from before an unlink is never a customer's choice.
      boolean stale = message.action() != null && (message.action().startsWith(ManagerPicker.PICK)
          || message.action().startsWith(ManagerPicker.MORE));
      // Decided before the message is marked as processed: the assistant's own path does that.
      if (number.shared() && !stale && !ManagerLinkService.holdsCode(message.text())) return false;
      if (processed.recordIfAbsent(message.id()) && !(number.shared() && stale)) {
        handshake.handle(phone, null, message.text(), now);
      }
      return true;
    }
    if (processed.recordIfAbsent(message.id()) && links.touch(link, now)) {
      respond(link, phone, message, now);
    }
    return true;
  }

  private void respond(Link link, String phone, Incoming message, Instant now) {
    List<Bot> bots = lines.owned(link.userId());
    String action = message.action();
    if (action != null) {
      if (action.startsWith(ManagerPicker.PICK)) {
        bots.stream().filter(b -> action.equals(ManagerPicker.PICK + ManagerPicker.key(b)))
            .findFirst().ifPresent(b -> select(link, bots, b, message, now));
      } else if (action.startsWith(ManagerPicker.MORE)) {
        picker.show(link, bots, action.substring(ManagerPicker.MORE.length()), false);
      } else {
        settle(link, bots, action);
      }
      return;
    }

    String text = message.text() == null ? "" : message.text().strip();
    String command = text.toLowerCase(Locale.ROOT);
    String lang = language(bots);
    if (command.equals("/unlink") || command.equals("/desvincular")) {
      handshake.unlink(link.userId(), link);
      delivery.fixed(phone, say(lang, "Teléfono desvinculado.", "Phone unlinked.",
          "Telèfon desvinculat."));
      return;
    }
    if (handshake.handle(phone, link, text, now)) return;
    if (bots.isEmpty()) {
      delivery.fixed(phone, "Crea un asistente en el panel. / Create an assistant here.\n"
          + base + "/dashboard");
      return;
    }
    if (command.equals("/bots") || command.equals("/asistentes")) {
      picker.show(link, bots, "", false);
      return;
    }
    Bot active = bots.size() == 1 ? bots.get(0)
        : bots.stream().filter(b -> b.id().equals(link.active())).findFirst().orElse(null);
    if (command.equals("/reset")) {
      if (active == null) picker.show(link, bots, "", false);
      else answer(link, active, message, text, now);
      return;
    }
    if (message.quotedId() != null) {
      // A forward names its own business, even if the owner subsequently switched.
      for (Bot bot : bots) {
        if (!bot.hasVerifiedAdminPhone()
            && chats.findByForwardWamid(bot.id(), message.quotedId()).isPresent()) {
          active = bot;
          break;
        }
      }
    } else if (bots.size() > 1 && !text.isBlank()) {
      var named = bots.stream().filter(b -> text.equalsIgnoreCase(b.name().strip())).toList();
      if (named.size() == 1 && named.get(0) != active) {
        select(link, bots, named.get(0), message, now);
        return;
      }
      if (named.size() > 1) {
        picker.show(link, bots, "", false);
        return;
      }
    }
    if (active == null) {
      if (!text.isBlank() && !links.hold(link, text, now)) return;
      picker.show(link, bots, "", message.voice() != null);
      return;
    }
    flush(link, bots, now);
    answer(link, active, message, text, now);
  }

  private void settle(Link link, List<Bot> bots, String action) {
    boolean yes = action.startsWith(OwnerProposalButtons.APPROVE);
    if (!yes && !action.startsWith(OwnerProposalButtons.DECLINE)) return;
    String id = action.substring(action.indexOf(':') + 1);
    proposals.findById(id).ifPresent(p -> bots.stream().filter(b -> b.id().equals(p.botId()))
        .findFirst().ifPresent(bot -> {
          try (var scope = SpendAttribution.forBot(bot.id().value())) {
            decisions.settleWhatsapp(bot.id(), WhatsappJid.ofManager(link.phone()), id, yes);
          }
        }));
  }

  private void select(Link link, List<Bot> bots, Bot bot, Incoming message, Instant now) {
    if (!bot.ownerId().equals(link.userId())) return;
    links.choose(link, bot.id(), now).ifPresent(choice -> {
      flush(link, bots, now);
      if (choice.text() != null) {
        answer(link, bot, message, choice.text(), now);
      } else {
        lines.open(bot, link).ifPresent(thread -> delivery.send(bot, thread, say(bot.language(),
            "¿En qué te ayudo?", "How can I help?", "En què et puc ajudar?")));
      }
    });
  }

  private void flush(Link link, List<Bot> bots, Instant now) {
    for (Bot bot : bots) {
      try {
        lines.live(bot).filter(Conversation::isManager)
            .filter(c -> c.jid().equals(WhatsappJid.ofManager(link.phone())))
            .ifPresent(thread -> ingest.flushOwner(bot, thread, now));
      } catch (RuntimeException failure) {
        log.warning("[manager] flush failed bot=" + bot.id().value() + " cause=" + failure.getClass().getSimpleName());
      }
    }
  }

  private void answer(Link link, Bot bot, Incoming message, String text, Instant now) {
    if (!bot.ownerId().equals(link.userId())) return;
    try (var scope = SpendAttribution.forBot(bot.id().value())) {
      lines.open(bot, link).ifPresent(thread -> ingest.managerMessage(bot, thread,
          new IngestCommand(number.phoneId(), message.id(), thread.jid(), false, text,
              message.voice(), null, null, null, null, null, null, null, null, null,
              message.quotedId()), now));
    }
  }
}
