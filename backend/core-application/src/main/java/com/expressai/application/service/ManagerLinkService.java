package com.expressai.application.service;

import static com.expressai.application.service.support.ManagerText.language;
import static com.expressai.application.service.support.ManagerText.say;
import static com.expressai.application.service.support.PhoneNumbers.masked;

import com.expressai.application.port.in.ManagerLinkUseCase;
import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.ManagerLinks.Link;
import com.expressai.application.service.support.LinkTokens;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.OwnerPhoneTeardown;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.UserId;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ManagerLinkService implements ManagerLinkUseCase {
  private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  private static final Pattern CODE = Pattern.compile(
      "(?i)(?<![a-z0-9])[a-z0-9]{5}-?[a-z0-9]{5}(?![a-z0-9])");
  private static final Logger log = Logger.getLogger(ManagerLinkService.class.getName());
  private final SecureRandom random = new SecureRandom();
  private final ManagerNumber number;
  private final ManagerLinks links;
  private final BotRepository bots;
  private final UserRepository users;
  private final AccountSecurityNotifier mail;
  private final OwnerPhoneTeardown teardown;
  private final BotAdminLinkCodeRepository legacy;
  private final OwnerThreadDelivery delivery;
  private final Clock clock;
  private final String base;

  public ManagerLinkService(ManagerNumber number, ManagerLinks links, BotRepository bots,
      UserRepository users, AccountSecurityNotifier mail, OwnerPhoneTeardown teardown,
      BotAdminLinkCodeRepository legacy, OwnerThreadDelivery delivery, Clock clock,
      @Value("${expressai.app.base-url}") String base) {
    this.number = number;
    this.links = links;
    this.bots = bots;
    this.users = users;
    this.mail = mail;
    this.teardown = teardown;
    this.legacy = legacy;
    this.delivery = delivery;
    this.clock = clock;
    this.base = base.replaceFirst("/+$", "");
  }

  @Override public Status status(UserId user) {
    number.request(user, bots);
    var line = number.forAccount(user, bots);
    Optional<Link> current = line.flatMap(n -> number.scope(links, n.phoneId()).byUser(user))
        .filter(l -> user.equals(l.userId()));
    return new Status(line.isPresent(), line.map(n -> n.digits()).orElse(null),
        mail.available(), current.isPresent(), current.map(l -> masked(l.phone())).orElse(null),
        current.map(Link::verifiedAt).orElse(null), line.isEmpty() && number.poolEnabled());
  }

  @Override public Code mint(UserId user) {
    var line = number.forAccount(user, bots).orElseThrow(() ->
        new AssistantConflictException("manager_unavailable", "Manager number unavailable."));
    if (!mail.available() && !links.firstEligible(user)) {
      throw new AssistantConflictException("confirmation_email_unavailable",
          "Platform email unavailable.");
    }
    String code = newCode();
    Instant expires = clock.now().plusSeconds(600);
    number.scope(links, line.phoneId()).mint(user, LinkTokens.sha256Hex(code), expires);
    return new Code(dashed(code), expires);
  }

  String newCode() {
    StringBuilder code = new StringBuilder();
    do {
      code.setLength(0);
      for (int i = 0; i < 10; i++) code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
    } while (!codeLike(code.toString()));
    return code.toString();
  }

  private static String dashed(String code) {
    return code.substring(0, 5) + "-" + code.substring(5);
  }

  /** A code mailed to the account for one phone. Hashed apart from the codes the dashboard shows,
   *  which prove the session but not the mailbox. */
  static String mailedHash(String phone, String code) {
    return LinkTokens.sha256Hex("mail:" + phone + ":" + code.replace("-", "").toUpperCase(Locale.ROOT));
  }

  boolean mailAvailable() {
    return mail.available();
  }

  /** Mails the code and returns what the phone is told: whose account it is and where to look. */
  String mailCode(UserId user, String phone, String code) {
    var account = users.findById(user).orElseThrow();
    String email = account.email().value();
    sendCode(email, phone, code);
    String name = firstName(account.name().orElse(""));
    return (name.isEmpty() ? "" : "¿Eres " + name + "? ")
        + "Para comprobar que la cuenta es tuya, hemos enviado un código a " + maskedEmail(email)
        + ". Escríbelo aquí; caduca en 15 minutos.\n\n"
        + (name.isEmpty() ? "" : "Are you " + name + "? ")
        + "To check that the account is yours, we emailed a code to " + maskedEmail(email)
        + ". Type it here; it expires in 15 minutes.";
  }

  void sendCode(String email, String phone, String code) {
    mail.send(email, "ExpressAi: " + dashed(code), """
        Tu código es %1$s
        Escríbelo en el chat de WhatsApp de ExpressAi en el teléfono %2$s. Caduca en 15 minutos.
        Si no has sido tú, ignora este mensaje y no compartas el código: da acceso a tu cuenta.

        Your code is %1$s
        Type it in the ExpressAi WhatsApp chat on the phone %2$s. It expires in 15 minutes.
        If this wasn't you, ignore this message and don't share the code: it gives access to your account.
        """.formatted(dashed(code), masked(phone)));
  }

  /** The owner typed their name and the phone may be a stranger's: one plain word, never a link. */
  private static String firstName(String name) {
    String first = name.strip().split("\\s+", 2)[0];
    return first.matches("[\\p{L}\\p{M}'’-]{2,30}") ? first : "";
  }

  private static String maskedEmail(String email) {
    return email.substring(0, 1) + "•••" + email.substring(email.indexOf('@'));
  }

  // Single-instance like webhook deduplication. No raw senders, messages or codes retained.
  private final Map<String, Attempts> attempts = new HashMap<>();
  private Instant nextCleanup = Instant.MIN;

  private static class Attempts {
    Instant until = Instant.MIN;
    Instant explainedUntil = Instant.MIN;
    int guesses;
  }

  private synchronized Attempts attempts(String phone, Instant now) {
    if (attempts.size() > 1000 && now.isAfter(nextCleanup)) {
      nextCleanup = now.plusSeconds(60);
      attempts.values().removeIf(a -> !a.until.isAfter(now) && !a.explainedUntil.isAfter(now));
    }
    return attempts.computeIfAbsent(LinkTokens.sha256Hex(phone), k -> new Attempts());
  }

  /** Scan the sentence, including a code following a ten-letter word. Reserve each guess
   * before lookup, even for concurrent webhooks. */
  boolean handle(String phone, Link linked, String text, Instant now) {
    return handle(number.phoneId(), phone, linked, text, now, now);
  }

  boolean handle(String sender, String phone, Link linked, String text, Instant now, Instant inbound) {
    if (linked != null) {
      Runnable refusal = refusal(linked, text, now);
      if (refusal == null) return false;
      refusal.run();
      return true;
    }
    Attempts state = attempts(phone, now);
    boolean missed = false;
    var matches = CODE.matcher(text == null ? "" : text);
    while (matches.find()) {
      if (!codeLike(matches.group())) continue;
      synchronized (state) {
        if (!state.until.isAfter(now)) {
          state.until = now.plusSeconds(3600);
          state.guesses = 0;
        }
        if (state.guesses >= 10) break;
        state.guesses++;
      }
      String hash = codeHash(matches.group());
      var scoped = number.scope(links, sender);
      var first = scoped.firstCode(mailedHash(phone, matches.group()), phone, now, inbound,
          user -> serves(user, sender));
      // Without platform mail the first link of an empty account has only the phone to prove it.
      if (first.isEmpty() && !mail.available()) {
        first = scoped.firstCode(hash, phone, now, inbound, user -> serves(user, sender));
      }
      if (first.isPresent()) {
        synchronized (state) { state.guesses = 0; }
        linked(first.get(), sender, phone);
        return true;
      }
      byte[] raw = new byte[32];
      random.nextBytes(raw);
      String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
      try {
        if (!number.scope(links, sender).stage(hash, phone, LinkTokens.sha256Hex(token), now, inbound,
            user -> {
              if (!serves(user, sender)) throw new IllegalStateException("Manager unavailable");
              confirmMail(user, phone, token);
            })) {
          missed = true;
          continue;
        }
      } catch (RuntimeException failed) {
        synchronized (state) { state.guesses = Math.max(0, state.guesses - 1); }
        log.warning("[manager] staging failed" + " cause=" + failed.getClass().getSimpleName());
        delivery.fixed(sender, phone, "Vuelve a enviar el código. / Please send the code again.");
        return true;
      }
      synchronized (state) { state.guesses = 0; }
      delivery.fixed(sender, phone, "Confirma en tu correo en 15 minutos. / Check your login email "
          + "and confirm within 15 minutes.");
      return true;
    }
    if (missed) {
      // Not the hourly text: whoever sent an expired code is waiting for an answer. The guess
      // limit bounds these.
      delivery.fixed(sender, phone, "Este código no es válido o ha caducado. Pulsa otra vez «Sí, empezar» o genera otro en el panel.\n"
          + "This code is invalid or has expired. Tap «Sí, empezar» again or get a new one in the dashboard.\n"
          + base + "/dashboard/account");
      return true;
    }
    synchronized (state) {
      if (state.explainedUntil.isAfter(now)) return true;
      state.explainedUntil = now.plusSeconds(3600);
    }
    delivery.fixed(sender, phone, "Vincula tu teléfono desde tu cuenta en el panel.\n"
        + "Link your phone from your dashboard account.\n" + base + "/dashboard/account");
    return true;
  }

  /** Only a live code is a link attempt. Anything else shaped like one ("anglo-saxon", an order
   *  number) is an ordinary message for the manager and must reach it. */
  Runnable refusal(Link linked, String text, Instant now) {
    var matches = CODE.matcher(text == null ? "" : text);
    while (matches.find()) {
      if (!number.scope(links, linked.phoneId()).active(codeHash(matches.group()), now)) continue;
      String lang = language(delivery.lines().owned(linked.userId()));
      return () -> delivery.fixed(delivery.lines().sender(linked), linked.phone(), say(lang,
          "Este teléfono ya está vinculado. Para usar otra cuenta, envía antes /desvincular.",
          "This phone is already linked. To use another account, send /unlink first.",
          "Este telèfon ja està vinculat. Per a usar un altre compte, envia abans /desvincular."));
    }
    return null;
  }

  /** Every code minted has a letter and a digit, so words and phone numbers are never one. */
  private static boolean codeLike(String value) {
    String code = value.replace("-", "").toUpperCase(Locale.ROOT);
    return code.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0)
        && code.chars().anyMatch(Character::isDigit) && code.chars().anyMatch(Character::isLetter);
  }

  static boolean holdsCode(String text) {
    return text != null && CODE.matcher(text).results().anyMatch(m -> codeLike(m.group()));
  }

  static java.util.List<String> codes(String text) {
    return CODE.matcher(text).results().map(java.util.regex.MatchResult::group)
        .filter(ManagerLinkService::codeLike).toList();
  }

  private static String codeHash(String code) {
    return LinkTokens.sha256Hex(code.replace("-", "").toUpperCase(Locale.ROOT));
  }

  private void confirmMail(UserId user, String phone, String token) {
    String lang = language(delivery.lines().owned(user));
    String subject = say(lang, "Confirma el acceso por WhatsApp", "Confirm WhatsApp access",
        "Confirma l’accés per WhatsApp");
    mail.send(users.findById(user).orElseThrow().email().value(), subject,
        subject + " · " + masked(phone) + "\n" + say(lang,
            "Si has sido tú, confirma en 15 minutos. Si no, ignora el mensaje.",
            "Confirm within 15 minutes if this was you. Otherwise ignore this email.",
            "Si has sigut tu, confirma en 15 minuts. Si no, ignora el missatge.")
            + "\n" + base + "/link-confirm?token=" + token + "&kind=manager");
  }


  private Optional<ManagerLinks.Pending> pending(String token) {
    return links.pending(LinkTokens.sha256Hex(token), clock.now())
        .filter(p -> serves(p.userId(), p.phoneId()));
  }

  private boolean serves(UserId user, String sender) {
    return number.forAccount(user, bots)
        .filter(n -> n.phoneId().equals(sender == null ? number.phoneId() : sender)).isPresent();
  }

  private Optional<Preview> previewOf(ManagerLinks.Pending p) {
    return users.findById(p.userId())
        .map(user -> new Preview(maskedEmail(user.email().value()), masked(p.phone())));
  }

  @Override public Optional<Preview> preview(String token) {
    return pending(token).flatMap(this::previewOf);
  }

  @Override public Optional<Preview> confirm(String token) {
    var pending = pending(token);
    var preview = pending.flatMap(this::previewOf);
    if (preview.isEmpty()) return Optional.empty();
    Instant now = clock.now();
    var next = pending.orElseThrow();
    var replaced = new java.util.ArrayList<Link>(1);
    var scoped = number.scope(links, next.phoneId());
    if (!scoped.confirm(LinkTokens.sha256Hex(token), now, (p, old) -> {
      if (!next.equals(p) || !serves(p.userId(), p.phoneId())) {
        throw new AssistantConflictException("manager_unavailable", "Manager number unavailable.");
      }
      old.filter(l -> !l.phone().equals(p.phone())
          || !java.util.Objects.equals(l.phoneId(), p.phoneId())).ifPresent(replaced::add);
      for (Bot bot : delivery.lines().owned(p.userId())) {
        replaced.forEach(l -> teardown.manager(bot, l.phone(), now));
        if (bot.hasVerifiedAdminPhone() && bot.adminPhone().filter(p.phone()::equals).isPresent()) {
          teardown.run(bot, now);
          legacy.delete(bot.id());
          bots.clearAdminPhone(bot);
        }
      }
    })) return Optional.empty();
    replaced.forEach(l -> notifyChange(l.userId(), l.phone(), false));
    linked(next.userId(), next.phoneId(), next.phone());
    return preview;
  }

  void linked(UserId user, String sender, String phone) {
    notifyChange(user, phone, true);
    var scoped = number.scope(links, sender);
    try {
      scoped.byUser(user).filter(l -> l.phone().equals(phone) && delivery.lines().current(l))
          .ifPresent(l -> {
            var owned = delivery.lines().owned(user);
            String lang = language(owned);
            delivery.fixed(delivery.lines().sender(l), phone, owned.isEmpty()
                ? ManagerSetup.welcome(lang) : say(lang,
              "✅ Teléfono vinculado. ¡Hola! Ya estoy aquí, en tu teléfono. ¿En qué te ayudo?",
              "✅ Phone linked. Hi, I'm here in your phone! How can I help?",
              "✅ Telèfon vinculat. Hola! Ja estic ací, en el teu telèfon. En què et puc ajudar?"));
          });
    } catch (RuntimeException failure) {
      log.warning("[manager] welcome failed" + " cause=" + failure.getClass().getSimpleName());
    }
  }

  @Override public void unlink(UserId user) {
    unlink(user, null).run();
  }

  Runnable unlink(UserId user, Link expected) {
    Instant now = clock.now();
    var removed = number.scope(links, expected == null ? null : expected.phoneId())
        .unlink(user, expected, old -> {
      for (Bot bot : delivery.lines().owned(user)) teardown.manager(bot, old.phone(), now);
    });
    return () -> removed.ifPresent(old -> notifyChange(user, old.phone(), false));
  }

  /** Only the transaction that removed this generation may answer on the former line. */
  void retire(Link link) {
    var removed = number.scope(links, link.phoneId()).unlink(link.userId(), link, old -> {
      for (Bot bot : delivery.lines().owned(old.userId())) teardown.manager(bot, old.phone(), clock.now());
    });
    if (removed.isEmpty()) return;
    notifyChange(link.userId(), link.phone(), false);
    delivery.fixed(delivery.lines().sender(link), link.phone(), say(language(delivery.lines().owned(link.userId())),
        "Este número ya no gestiona tu cuenta. Abre tu cuenta en el panel.",
        "This number no longer manages your account. Open your account in the dashboard.",
        "Este número ja no gestiona el teu compte. Obri el teu compte en el tauler.")
        + "\n" + base + "/dashboard/account");
  }

  private void notifyChange(UserId user, String phone, boolean linked) {
    try {
      var owned = delivery.lines().owned(user);
      Set<String> recipients = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
      users.findById(user).ifPresent(u -> recipients.add(u.email().value()));
      owned.forEach(b -> b.notificationEmail().ifPresent(e -> recipients.add(e.value())));
      String lang = language(owned);
      String title = linked ? say(lang, "WhatsApp vinculado", "WhatsApp linked", "WhatsApp vinculat")
          : say(lang, "WhatsApp desvinculado", "WhatsApp unlinked", "WhatsApp desvinculat");
      for (String to : recipients) {
        try {
          mail.send(to, title, title + " · " + masked(phone) + "\n" + say(lang,
              "Si no has sido tú, revisa el acceso a tu cuenta.",
              "If this wasn't you, secure your account.",
              "Si no has sigut tu, revisa l’accés al compte.") + "\n" + base + "/dashboard/account");
        } catch (RuntimeException failure) {
          log.warning("[manager] notice failed" + " cause=" + failure.getClass().getSimpleName());
        }
      }
    } catch (RuntimeException failure) {
      log.warning("[manager] account lookup failed" + " cause=" + failure.getClass().getSimpleName());
    }
  }
}
