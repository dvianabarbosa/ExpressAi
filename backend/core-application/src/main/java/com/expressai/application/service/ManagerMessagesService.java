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
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

/** Resolve the sender before allowing a sharing assistant to claim customer messages. */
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
  private final ManagerInviteService invitations;
  private final ManagerSetup setup;
  private final ManagerStartService starts;

  public ManagerMessagesService(ManagerNumber number, ProcessedMessageStore processed,
      ManagerLinks links, ManagerLinkService handshake, ManagerPicker picker,
      OwnerThreadDelivery delivery, AssistantProposalRepository proposals,
      AssistantProposalUseCase decisions, IngestIncomingWhatsappMessageService ingest,
      WebChatRepository chats, Clock clock, ManagerInviteService invitations, ManagerSetup setup,
      ManagerStartService starts) {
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
    this.invitations = invitations;
    this.setup = setup;
    this.starts = starts;
  }

  @Override public boolean matches(String phoneNumberId) {
    return number.matches(phoneNumberId) || number.listed(phoneNumberId);
  }

  @Override public boolean shared(String id) {
    return number.matches(id) && number.shared();
  }

  @Override public boolean manages(String phoneNumberId, String phone) {
    return matches(phoneNumberId) && phone != null && number.scope(links, phoneNumberId).byPhone(phone).isPresent();
  }

  @Override public boolean selfChat(String id, String phone) {
    return shared(id) && number.number().equals(PhoneNumbers.digitsOnly(phone));
  }

  @Override public void deliveryFailed(String receiver, String messageId, String reason) {
    invitations.deliveryFailed(receiver, messageId, reason);
  }

  @Override public void observeWaba(String id, String wabaId) {
    if (number.matches(id)) links.retainWaba(wabaId);
  }

  @Override public boolean privateEvent(String phoneNumberId, String phone, String id, Instant at) {
    String digits = PhoneNumbers.digitsOnly(phone);
    if (number.available() && number.number().equals(digits)) return true;
    String hash = id == null ? null : LinkTokens.sha256Hex(id);
    if (!matches(phoneNumberId)) return links.protectedEvent(phoneNumberId, digits, hash, at);
    ManagerLinks links = number.scope(this.links, phoneNumberId);
    if (digits == null || links.managerDigits(digits) || (hash != null && links.routed(hash))) return true;
    Link current = links.byPhone(digits).orElse(null);
    if (current == null && !links.past(digits, at)) {
      return links.protectedEvent(phoneNumberId, digits, hash, at);
    }
    if (hash != null) links.observe(hash, current);
    return true;
  }

  boolean receive(Incoming message) {
    return receive(number.phoneId(), message);
  }

  @Override public boolean receive(String receiver, Incoming message) {
    if (!matches(receiver)) return true;
    ManagerLinks links = number.scope(this.links, receiver);
    boolean shared = shared(receiver);
    String phone = PhoneNumbers.digitsOnly(message.phone());
    if (number.number().equals(phone) || links.managerDigits(phone)) return true;
    if (message.id() == null || message.id().isBlank()) {
      if (ManagerInviteService.button(message.action()) || ManagerStartService.button(message.action())) return true;
      return !shared || ManagerLinkService.holdsCode(message.text()) || privateEvent(receiver, phone, null, message.receivedAt());
    }
    if (phone == null || !phone.matches("[1-9][0-9]{1,14}")) return true;
    Instant now = clock.now();
    Link link = links.byPhone(phone).filter(l -> phone.equals(l.phone())).orElse(null);
    Instant at = message.receivedAt() == null || message.receivedAt().isAfter(now)
        ? now : message.receivedAt();
    String hash = LinkTokens.sha256Hex(message.id());
    // Even expired, foreign and repeated buttons are private. The store consumes a live
    // token atomically, so a retry after a rollback can safely try again.
    if (ManagerInviteService.button(message.action())) {
      links.remember(hash, null);
      if (link == null && (!invitations.mailsCode(message.action())
          || processed.recordIfAbsent(message.id()))) invitations.tap(receiver, phone, message.action(), now, at);
      return true;
    }
    boolean start = ManagerStartService.button(message.action());
    if (start || (link == null && starts.talking(receiver, phone, message.text(), now))) {
      links.remember(hash, null);
      if (link == null && processed.recordIfAbsent(message.id())) {
        if (start) starts.tap(receiver, phone, message.action(), now);
        else starts.answer(receiver, phone, message.text(), now, at);
      }
      return true;
    }
    if (link == null && links.routed(hash)) return true;
    boolean privateQuote = link == null && message.quotedId() != null
        && links.routed(LinkTokens.sha256Hex(message.quotedId()));
    boolean historical = message.receivedAt() == null
        ? link == null && links.past(phone, null) : links.past(phone, at);
    if (link == null && !shared && !historical && message.text() != null
        && !ManagerLinkService.holdsCode(message.text()) && invitations.hint(receiver, phone, now)) {
      links.remember(hash, null);
      return true;
    }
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
      if (shared && !stale && !ManagerLinkService.holdsCode(message.text())) return false;
      links.remember(hash, null);
      if (processed.recordIfAbsent(message.id()) && !(shared && stale)) {
        handshake.handle(receiver, phone, null, message.text(), now, at);
      }
      return true;
    }
    if (!lines.serves(link)) {
      links.remember(hash, null);
      if (processed.recordIfAbsent(message.id())) handshake.retire(link);
      return true;
    }
    links.remember(hash, link);
    Effects effects = new Effects();
    links.process(hash, link, () -> {
      if (!links.touch(link, at)) throw new IllegalStateException("manager touch failed");
    }, () -> {
      if (lines.current(link) && (at.isAfter(now.minusSeconds(86400))
          || link.inbound().isAfter(now.minusSeconds(86400)))) {
        var bots = lines.owned(link.userId());
        if (!unlink(message) || forward(bots, message) != null) flush(link, bots, now);
      }
    }, current -> {
      if (!lines.current(current)) return;
      respond(hash, current, phone, message, now, effects);
      // Durable work, including reset, unlink and admission to EXECUTING, is the effect.
      if (effects.deferred == null) links.complete(hash, current);
    });
    Runnable effect = effects.afterCommit;
    if (effects.deferred != null) {
      // Until this compare-and-set, a redelivery can rebuild the effect from its own payload.
      effect = effects.deferred.get();
      if (!lines.current(link) || !links.complete(hash, link)) return true;
    }
    if (effect == null) return true;
    try {
      effect.run();
    } catch (RuntimeException failure) {
      log.warning("[manager] effect failed cause=" + failure.getClass().getSimpleName());
      if (!lines.current(link)) return true;
      // Never retried: it may have happened.
      delivery.fixed(lines.sender(link), phone, say(language(lines.owned(link.userId())),
          "Algo ha fallado. Antes de repetirlo, comprueba en el panel si se ha hecho.",
          "Something failed. Before you repeat it, check in the dashboard whether it was done.",
          "Alguna cosa ha fallat. Abans de repetir-ho, comprova en el tauler si s’ha fet."));
    }
    return true;
  }

  private static final class Effects {
    Runnable afterCommit;
    java.util.function.Supplier<Runnable> deferred;

    void defer(Runnable action) { deferred = () -> action; }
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
  private void respond(String hash, Link link, String phone, Incoming message, Instant now,
      Effects effects) {
    List<Bot> bots = lines.owned(link.userId());
    String action = message.action();
    String text = message.text() == null ? "" : message.text().strip();
    String command = text.toLowerCase(Locale.ROOT);
    String lang = language(bots);
    ManagerLinks links = number.scope(this.links, link.phoneId());
    var deferred = links.deferred(hash);
    if (deferred.isPresent()) {
      if ("picker".equals(deferred.get())) {
        effects.defer(() -> picker.show(link, bots, "", message.voice() != null));
      } else if ("buttons".equals(deferred.get())) {
        bots.stream().filter(b -> b.id().equals(link.active())).findFirst().ifPresent(b ->
            effects.defer(ingest.redisplay(b, lines.open(b, link).orElseThrow(), now)));
      } else if (deferred.get().startsWith("ask:")) {
        bots.stream().filter(b -> b.id().value().equals(deferred.get().substring(4)))
            .findFirst().ifPresent(b -> greet(link, b, effects));
      }
      return;
    }
    Bot forward = forward(bots, message);
    if (forward == null && unlink(message)) {
      Runnable notice = handshake.unlink(link.userId(), link);
      effects.afterCommit = () -> {
        notice.run();
        delivery.fixed(lines.sender(link), phone, say(lang, "Teléfono desvinculado.", "Phone unlinked.",
            "Telèfon desvinculat."));
      };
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
        effects.defer(() ->
            picker.show(link, bots, action.substring(ManagerPicker.MORE.length()), false));
      } else {
        settle(link, bots, action, effects);
      }
      return;
    }

    Runnable refusal = handshake.refusal(link, text, now);
    if (refusal != null) {
      effects.defer(refusal);
      return;
    }
    if (bots.isEmpty()) {
      String reply = setup.answer(links, link, message, text, now);
      effects.afterCommit = () -> {
        if (!lines.current(link)) return;
        // The last answer creates the assistant. Its chat keeps the reply, which asks the question
        // the owner answers next.
        Bot created = lines.owned(link.userId()).stream().findFirst().orElse(null);
        var thread = created == null ? java.util.Optional.<Conversation>empty()
            : lines.open(created, link);
        if (thread.isPresent()) delivery.post(created, thread.get(), reply, now, false);
        else delivery.fixed(lines.sender(link), phone, reply);
      };
      return;
    }
    if (command.equals("/bots") || command.equals("/asistentes")) {
      effects.defer(() -> picker.show(link, bots, "", false));
      return;
    }
    Bot active = bots.stream().filter(b -> b.id().equals(link.active())).findFirst().orElse(null);
    if (link.active() != null && active == null) return;
    if (command.equals("/reset")) {
      if (active == null) effects.defer(() -> picker.show(link, bots, "", false));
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
        effects.defer(() -> picker.show(link, bots, "", false));
        return;
      }
    }
    if (active == null) {
      if (!text.isBlank() && !links.hold(link, text, now)) {
        var current = links.byUser(link.userId()).filter(l -> link.phone().equals(l.phone())
            && link.verifiedAt().equals(l.verifiedAt())).orElseThrow();
        if (current.active() == null) {
          effects.defer(() -> delivery.fixed(lines.sender(link), phone, say(lang,
              "Límite de 4096 caracteres. He conservado lo anterior. Elige un asistente y reenvía el último mensaje.",
              "4096 character limit. I kept the earlier text. Choose an assistant and resend the last message.",
              "Límit de 4096 caràcters. He conservat el text anterior. Tria un assistent i reenvia l’últim missatge.")));
          return;
        }
        Bot selected = bots.stream().filter(b -> b.id().equals(current.active()))
            .findFirst().orElseThrow();
        answer(current, selected, message, text, now, effects);
        return;
      }
      links.defer(hash, "picker");
      effects.defer(() -> picker.show(link, bots, "", message.voice() != null));
      return;
    }
    answer(link, active, message, text, now, effects);
  }

  private void settle(Link link, List<Bot> bots, String action, Effects effects) {
    boolean yes = action.startsWith(OwnerProposalButtons.APPROVE);
    if (!yes && !action.startsWith(OwnerProposalButtons.DECLINE)) return;
    String id = action.substring(action.indexOf(':') + 1);
    proposals.findById(id).ifPresent(p -> bots.stream().filter(b -> b.id().equals(p.botId()))
        .findFirst().ifPresent(bot -> {
          Runnable admitted = decisions.admitWhatsapp(bot.id(), WhatsappJid.ofManager(link.phone()),
              id, yes, link.verifiedAt());
          if (admitted != null) effects.afterCommit = scoped(bot, admitted);
        }));
  }

  private void select(Link link, Bot bot, Incoming message, Instant now, Effects effects) {
    if (!bot.ownerId().equals(link.userId())) return;
    ManagerLinks links = number.scope(this.links, link.phoneId());
    links.choose(link, bot.id(), now).ifPresent(choice -> {
      if (choice.text() != null) {
        // A held question is never a fresh command or approval. Enqueue and consume atomically.
        ingest.managerQuestion(bot, lines.open(bot, link).orElseThrow(), choice.text(), now);
      } else {
        links.defer(LinkTokens.sha256Hex(message.id()), "ask:" + bot.id().value());
        greet(link, bot, effects);
      }
    });
  }

  private void greet(Link link, Bot bot, Effects effects) {
    lines.open(bot, link).ifPresent(thread -> effects.defer(() ->
        delivery.send(bot, thread, say(bot.language(),
            "¿En qué te ayudo?", "How can I help?", "En què et puc ajudar?"))));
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
      Effects effects) {
    if (!bot.ownerId().equals(link.userId())) return;
    Conversation thread = lines.open(bot, link).orElseThrow();
    if (message.media() != null) {
      effects.defer(scoped(bot, () -> ingest.ownerFile(bot, thread, lines.sender(link),
          link.verifiedAt(), message.receivedAt(), message.media())));
      return;
    }
    if (IngestIncomingWhatsappMessageService.onlyQueues(text, message.voice())) {
      ingest.managerQuestion(bot, thread, text, now);
      return;
    }
    ManagerLinks links = number.scope(this.links, link.phoneId());
    Instant sent = message.receivedAt();
    boolean ordered = !message.retry() && sent != null && sent.isAfter(link.inbound())
        && !links.retried(LinkTokens.sha256Hex(message.id()))
        && links.byUser(link.userId()).filter(l -> !l.inbound().isAfter(sent)
            && (l.active() == null || bot.id().equals(l.active()))).isPresent();
    var command = new IngestCommand(lines.sender(link), message.id(), thread.jid(), false, text,
        message.voice(), null, null, null, null, null, null, null, null, null,
        message.quotedId(), ordered ? sent : null);
    if (message.voice() != null) {
      effects.deferred = () -> scoped(bot, ingest.prepareManagerVoice(bot, link, command));
    } else {
      Runnable admitted = ingest.managerText(bot, link, thread, command, text, now, action -> {
        if (!text.isBlank()) links.defer(LinkTokens.sha256Hex(message.id()), "buttons");
        effects.defer(scoped(bot, action));
      });
      if (admitted != null) effects.afterCommit = scoped(bot, admitted);
    }
  }

  private static Runnable scoped(Bot bot, Runnable action) {
    return () -> {
      try (var scope = SpendAttribution.forBot(bot.id().value())) {
        action.run();
      }
    };
  }
}
