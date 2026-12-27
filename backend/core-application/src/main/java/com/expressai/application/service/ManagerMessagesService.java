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
import com.expressai.application.service.support.LinkTokens;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.ManagerPicker;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.service.support.OwnerProposalButtons;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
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

  @Override public boolean privateEvent(String phoneNumberId, String phone, String id, Instant at) {
    if (!matches(phoneNumberId)) return false;
    String digits = PhoneNumbers.digitsOnly(phone);
    if (digits == null || number.number().equals(digits)) return true;
    String hash = id == null ? null : LinkTokens.sha256Hex(id);
    if (hash != null && links.routed(hash)) return true;
    if (!manages(phoneNumberId, digits) && !links.past(digits, at)) return false;
    if (hash != null) links.remember(hash, null);
    return true;
  }

  @Override public boolean receive(Incoming message) {
    if (!number.available()) return true;
    String phone = PhoneNumbers.digitsOnly(message.phone());
    if (number.number().equals(phone)) return true;
    if (message.id() == null || message.id().isBlank()) {
      return !number.shared() || privateEvent(number.phoneId(), phone, null, message.receivedAt());
    }
    if (phone == null || !phone.matches("[1-9][0-9]{1,14}")) return true;
    Instant now = clock.now();
    Link link = links.byPhone(phone).filter(l -> phone.equals(l.phone())).orElse(null);
    Instant at = message.receivedAt() == null || message.receivedAt().isAfter(now)
        ? now : message.receivedAt();
    String hash = LinkTokens.sha256Hex(message.id());
    if (link == null && links.routed(hash)) return true;
    boolean privateQuote = link == null && message.quotedId() != null
        && links.routed(LinkTokens.sha256Hex(message.quotedId()));
    boolean historical = message.receivedAt() == null
        ? link == null && links.past(phone, null) : links.past(phone, at);
    if (privateQuote || historical
        || (link != null && !at.plusSeconds(1).isAfter(link.verifiedAt()))) {
      links.remember(hash, null);
      return true;
    }
    if (link == null) {
      // A list left over from before an unlink is never a customer's choice.
      boolean stale = message.action() != null && (message.action().startsWith(ManagerPicker.PICK)
          || message.action().startsWith(ManagerPicker.MORE));
      // Decided before the message is marked as processed: the assistant's own path does that.
      if (number.shared() && !stale && !ManagerLinkService.holdsCode(message.text())) return false;
      links.remember(hash, null);
      if (processed.recordIfAbsent(message.id()) && !(number.shared() && stale)) {
        handshake.handle(phone, null, message.text(), now, at);
      }
      return true;
    }
    links.remember(hash, link);
    // Nothing leaves this server inside the transaction: a rollback would forget that it was sent
    // and the retry would do it again. So the claim commits first and each effect runs once.
    List<Runnable> held = new ArrayList<>();
    List<Runnable> effects = new ArrayList<>();
    try {
      links.process(hash, link, () -> {
        if (!links.touch(link, at)) throw new IllegalStateException("manager touch failed");
        if (at.isAfter(now.minusSeconds(86400)) || link.inbound().isAfter(now.minusSeconds(86400))) {
          var bots = lines.owned(link.userId());
          if (!unlink(message) || forward(bots, message) != null) {
            held.add(() -> flush(link, bots, now));
          }
        }
      }, current -> respond(current, phone, message, now, effects));
    } finally {
      held.forEach(Runnable::run);
    }
    try {
      effects.forEach(Runnable::run);
    } catch (RuntimeException failure) {
      log.log(Level.WARNING, "[manager] effect failed", failure);
      // Never retried: it may have happened.
      delivery.fixed(phone, say(language(lines.owned(link.userId())),
          "Algo ha fallado. Antes de repetirlo, comprueba en el panel si se ha hecho.",
          "Something failed. Before you repeat it, check in the dashboard whether it was done.",
          "Alguna cosa ha fallat. Abans de repetir-ho, comprova en el tauler si s’ha fet."));
    }
    return true;
  }

  private static boolean unlink(Incoming message) {
    if (message.action() != null || message.text() == null) return false;
    String text = message.text().strip();
    return text.equalsIgnoreCase("/unlink") || text.equalsIgnoreCase("/desvincular");
  }

  private Bot forward(List<Bot> bots, Incoming message) {
    return message.quotedId() == null ? null : bots.stream()
        .filter(b -> chats.findByForwardWamid(b.id(), message.quotedId()).isPresent())
        .findFirst().orElse(null);
  }

  /** Runs in the claim's transaction. Whatever sends, calls a service or acts goes to effects. */
  private void respond(Link link, String phone, Incoming message, Instant now,
      List<Runnable> effects) {
    List<Bot> bots = lines.owned(link.userId());
    String action = message.action();
    String text = message.text() == null ? "" : message.text().strip();
    String command = text.toLowerCase(Locale.ROOT);
    String lang = language(bots);
    Bot forward = forward(bots, message);
    if (forward == null && unlink(message)) {
      handshake.unlink(link.userId(), link);
      effects.add(() -> delivery.fixed(phone, say(lang, "Teléfono desvinculado.", "Phone unlinked.",
          "Telèfon desvinculat.")));
      return;
    }
    if (forward != null) {
      if (!forward.hasVerifiedAdminPhone()) {
        ingest.managerForward(forward, lines.open(forward, link).orElseThrow(), message.quotedId(),
            text, now);
      }
      return;
    }
    if (action != null) {
      if (action.startsWith(ManagerPicker.PICK)) {
        bots.stream().filter(b -> action.equals(ManagerPicker.PICK + ManagerPicker.key(b)))
            .findFirst().ifPresent(b -> select(link, b, message, now, effects));
      } else if (action.startsWith(ManagerPicker.MORE)) {
        effects.add(() ->
            picker.show(link, bots, action.substring(ManagerPicker.MORE.length()), false));
      } else {
        effects.add(() -> settle(link, bots, action));
      }
      return;
    }

    if (handshake.handle(phone, link, text, now)) return;
    if (bots.isEmpty()) {
      effects.add(() -> delivery.fixed(phone,
          "Crea un asistente en el panel. / Create an assistant here.\n" + base + "/dashboard"));
      return;
    }
    if (command.equals("/bots") || command.equals("/asistentes")) {
      effects.add(() -> picker.show(link, bots, "", false));
      return;
    }
    Bot active = bots.size() == 1 ? bots.get(0)
        : bots.stream().filter(b -> b.id().equals(link.active())).findFirst().orElse(null);
    if (command.equals("/reset")) {
      if (active == null) effects.add(() -> picker.show(link, bots, "", false));
      else answer(link, active, message, text, now, effects);
      return;
    }
    if (message.quotedId() == null && bots.size() > 1 && !text.isBlank()) {
      var named = bots.stream().filter(b -> text.equalsIgnoreCase(b.name().strip())).toList();
      if (named.size() == 1 && named.get(0) != active) {
        select(link, named.get(0), message, now, effects);
        return;
      }
      if (named.size() > 1) {
        effects.add(() -> picker.show(link, bots, "", false));
        return;
      }
    }
    if (active == null) {
      if (!text.isBlank() && !links.hold(link, text, now)) {
        var current = links.byUser(link.userId()).filter(l -> link.phone().equals(l.phone())
            && link.verifiedAt().equals(l.verifiedAt())).orElseThrow();
        Bot selected = bots.stream().filter(b -> b.id().equals(current.active()))
            .findFirst().orElseThrow();
        answer(current, selected, message, text, now, effects);
        return;
      }
      effects.add(() -> picker.show(link, bots, "", message.voice() != null));
      return;
    }
    answer(link, active, message, text, now, effects);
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

  private void select(Link link, Bot bot, Incoming message, Instant now, List<Runnable> effects) {
    if (!bot.ownerId().equals(link.userId())) return;
    links.choose(link, bot.id(), now).ifPresent(choice -> {
      if (choice.text() != null) {
        answer(link, bot, message, choice.text(), now, effects);
      } else {
        lines.open(bot, link).ifPresent(thread -> effects.add(() ->
            delivery.send(bot, thread, say(bot.language(),
                "¿En qué te ayudo?", "How can I help?", "En què et puc ajudar?"))));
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

  private void answer(Link link, Bot bot, Incoming message, String text, Instant now,
      List<Runnable> effects) {
    if (!bot.ownerId().equals(link.userId())) return;
    Conversation thread = lines.open(bot, link).orElseThrow();
    // A question is only stored and queued, so it commits with the claim.
    if (IngestIncomingWhatsappMessageService.onlyQueues(text, message.voice())) {
      ask(bot, thread, message, text, now);
    } else {
      effects.add(() -> ask(bot, thread, message, text, now));
    }
  }

  private void ask(Bot bot, Conversation thread, Incoming message, String text, Instant now) {
    try (var scope = SpendAttribution.forBot(bot.id().value())) {
      ingest.managerMessage(bot, thread,
          new IngestCommand(number.phoneId(), message.id(), thread.jid(), false, text,
              message.voice(), null, null, null, null, null, null, null, null, null,
              message.quotedId()), now);
    }
  }
}
