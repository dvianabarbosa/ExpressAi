package com.expressai.application.service;

import static com.expressai.application.service.support.LinkTokens.sha256Hex;

import com.expressai.application.log.LogText;
import com.expressai.application.port.in.ManagerInviteUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ManagerInvites;
import com.expressai.application.port.out.ManagerInvites.Hint;
import com.expressai.application.port.out.ManagerInvites.Waiting;
import com.expressai.application.port.out.ManagerPool.Line;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.ManagerWelcome;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.id.UserId;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class ManagerInviteService implements ManagerInviteUseCase {
  private static final String JOIN = "MANAGER_JOIN:";
  private static final String NOT_ME = "MANAGER_NOT_ME:";
  private static final Logger log = Logger.getLogger(ManagerInviteService.class.getName());
  private final SecureRandom random = new SecureRandom();
  private final ManagerInvites invites;
  private final ManagerNumber number;
  private final BotRepository bots;
  private final ManagerWelcome welcome;
  private final OwnerThreadDelivery delivery;
  private final ManagerLinkService links;
  private final Clock clock;
  private final String base;

  public ManagerInviteService(ManagerInvites invites, ManagerNumber number, BotRepository bots,
      ManagerWelcome welcome, OwnerThreadDelivery delivery, ManagerLinkService links, Clock clock,
      @Value("${expressai.app.base-url}") String base) {
    this.invites = invites;
    this.number = number;
    this.bots = bots;
    this.welcome = welcome;
    this.delivery = delivery;
    this.links = links;
    this.clock = clock;
    this.base = base.replaceFirst("/+$", "");
  }

  private record Target(Line line, String waba, boolean approved) {}

  private Target target(UserId user) {
    Line line = number.forAccount(user, bots).orElse(null);
    String waba = line == null ? null : welcome.waba(line);
    return new Target(line, waba, welcome.approved(waba));
  }

  @Override public Status status(UserId user) {
    var current = invites.current(user, clock.now());
    if (current.state() == State.WAITING) {
      // Polled until the message leaves. Only the tick needs Meta's answer.
      return new Status(current.state(), current.maskedPhone(), true, true);
    }
    return status(user, target(user));
  }

  private Status status(UserId user, Target target) {
    var current = invites.current(user, clock.now());
    return new Status(current.state(), current.maskedPhone(), 
        target.line() != null || number.poolEnabled(), target.line() == null || target.approved());
  }

  @Override public Status invite(UserId user, String raw) {
    if (raw == null || !raw.strip().matches("[+]?[0-9 ()-]+")
        || PhoneNumbers.toE164OrNull(raw) == null) {
      throw new AssistantConflictException("manager_invalid_phone", "Invalid phone.");
    }
    String phone = PhoneNumbers.digitsOnly(raw);
    if (number.number().equals(phone)) {
      throw new AssistantConflictException("manager_own_number", "Manager number.");
    }
    if (!number.serves(user, bots)) {
      invites.check(user, phone, clock.now());
      number.requestInvitation(user, bots);
    }
    Target target = target(user);
    var item = invites.optIn(user, phone, clock.now(), target.line() != null && !target.approved());
    if (target.approved()) item.ifPresent(i -> send(i, target));
    return status(user, target);
  }

  @Scheduled(fixedDelay = 60000)
  public void tick() {
    for (Waiting item : invites.waiting()) {
      try {
        Target target = target(item.user());
        if (target.approved()) send(item, target);
      } catch (RuntimeException failure) {
        log.warning("[manager-invite] tick failed id=" + item.id());
      }
    }
  }

  private void send(Waiting item, Target target) {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    String receiver = target.line().phoneId();
    try {
      if (!invites.claim(item, receiver, sha256Hex(token), clock.now(),
          () -> number.forAccount(item.user(), bots).filter(target.line()::equals)
              .map(welcome::waba).filter(target.waba()::equals).isPresent())) return;
    } catch (AssistantConflictException refused) {
      invites.fail(item.id(), State.WAITING);
      throw refused;
    }
    try {
      String id = delivery.invitation(receiver, item.phone(), new TemplateMessage(ManagerWelcome.NAME,
          ManagerWelcome.LANGUAGE, List.of(), List.of(), List.of(JOIN + token, NOT_ME + token)));
      if (id == null || id.isBlank()) invites.fail(item.id(), State.SENT);
      else invites.accepted(item.id(), sha256Hex(id));
    } catch (WhatsappSendException failure) {
      if (refusal(failure)) {
        invites.refused(item.id(), reason(failure));
      }
      log.warning("[manager-invite] id=" + item.id() + " status=" + failure.httpStatus()
          + " code=" + failure.metaCode());
    } catch (RuntimeException uncertain) {
      // The request may have reached Meta. Never release or repeat this claim.
      log.warning("[manager-invite] uncertain id=" + item.id());
    }
  }

  /** Only a 4xx. A gateway error or a timeout can follow an accepted message. */
  static boolean refusal(WhatsappSendException failure) {
    return failure.httpStatus() >= 400 && failure.httpStatus() < 500 && failure.httpStatus() != 408;
  }

  static String reason(WhatsappSendException failure) {
    return failure.metaCode() == null ? "HTTP " + failure.httpStatus() : "Meta error " + failure.metaCode();
  }

  void deliveryFailed(String receiver, String messageId, String reason) {
    invites.deliveryFailed(receiver, sha256Hex(messageId),
        // The text is kept for months, the phone is not.
        reason == null ? "no reason given" : LogText.bounded(reason.replaceAll("\\d{7,}", "…")));
  }

  static boolean button(String action) {
    return action != null && (action.startsWith(JOIN) || action.startsWith(NOT_ME));
  }

  private static final int CODES_PER_HOUR = 5;

  // Single-instance like the link guesses. Only phones that accepted a live invitation get here.
  private final Map<String, Mails> mails = new ConcurrentHashMap<>();

  private static class Mails {
    final Instant until;
    Instant last = Instant.MIN;
    int sent;

    Mails(Instant until) { this.until = until; }
  }

  /** Each of these taps mails a code and leaves the button live: a repeated delivery is not a tap. */
  boolean mailsCode(String action) {
    return action.startsWith(JOIN) && links.mailAvailable();
  }

  void tap(String receiver, String phone, String action, Instant now, Instant inbound) {
    if (!mailsCode(action)) {
      answer(receiver, phone, action, null, now, inbound);
      return;
    }
    mails.values().removeIf(m -> !m.until.isAfter(now));
    Mails mine = mails.computeIfAbsent(sha256Hex(phone), k -> new Mails(now.plusSeconds(3600)));
    synchronized (mine) {
      // A double tap must not replace the code just mailed.
      if (mine.last.plusSeconds(20).isAfter(now)) return;
      if (mine.sent >= CODES_PER_HOUR) {
        mine.last = now;
        delivery.fixed(receiver, phone, "Has pedido demasiados códigos. Prueba dentro de una hora.\n"
            + "Too many codes. Try again in an hour.");
        return;
      }
      String code = links.newCode();
      var user = answer(receiver, phone, action, ManagerLinkService.mailedHash(phone, code), now, inbound);
      if (user.isEmpty()) return;
      String told;
      try {
        told = links.mailCode(user.get(), phone, code);
        mine.sent++;
        mine.last = now;
      } catch (RuntimeException failure) {
        log.warning("[manager-invite] code mail failed cause=" + failure.getClass().getSimpleName());
        told = "No hemos podido enviar el código a tu correo. Pulsa otra vez «Sí, empezar».\n"
            + "We could not email your code. Tap «Sí, empezar» again.";
      }
      delivery.fixed(receiver, phone, told);
    }
  }

  /** Settles the button. Returns the account that now waits for its mailed code, if any. */
  private Optional<UserId> answer(String receiver, String phone, String action, String codeHash,
      Instant now, Instant inbound) {
    boolean join = action.startsWith(JOIN);
    String token = action.substring(join ? JOIN.length() : NOT_ME.length());
    if (!token.matches("[A-Za-z0-9_-]{43}")) return Optional.empty();
    var settled = invites.answer(receiver, phone, sha256Hex(token), join, codeHash, now, inbound,
        user -> number.forAccount(user, bots).filter(l -> receiver.equals(l.phoneId())).isPresent());
    settled.ifPresent(answer -> {
      switch (answer.outcome()) {
        case CODE_NEEDED -> { }
        case JOINED -> links.linked(answer.user(), receiver, phone);
        case DECLINED -> delivery.fixed(receiver, phone,
            "Lo siento. No volveremos a enviarte invitaciones.");
        case HAS_ASSISTANT -> delivery.fixed(receiver, phone,
            "Ya tienes un asistente. Vincula tu teléfono desde el panel.\n"
                + base + "/dashboard/account");
      }
    });
    return settled.filter(a -> a.outcome() == ManagerInvites.Outcome.CODE_NEEDED)
        .map(ManagerInvites.Answer::user);
  }

  boolean hint(String receiver, String phone, Instant now) {
    Hint hint = invites.hint(receiver, phone, now);
    if (hint == Hint.REMIND) {
      delivery.fixed(receiver, phone, "Usa los botones de la invitación para responder. "
          + "Si ya has pulsado «Sí, empezar», escribe aquí el código que hemos enviado a tu correo.");
    }
    return hint != Hint.NONE;
  }
}
