package com.expressai.application.service.support;

import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.User;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Emails the account owner's LOGIN address whenever a bot's WhatsApp admin phone is linked or
 * unlinked (security review 2026-11-02). The linked phone can read every customer conversation
 * and, through the agent, the owner's mailbox, so a link must never happen in silence. The
 * login address is deliberately not the bot's notification email: that mailbox is the one the
 * handshake trusts, so it is the one an attacker would hold. Best-effort: a failed alert is
 * logged and never undoes the link or unlink it reports.
 */
@Component
public class AdminLinkAlerts {

  private static final Logger log = Logger.getLogger(AdminLinkAlerts.class.getName());
  private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

  private final UserRepository users;
  private final AccountSecurityNotifier notifier;
  private final String appBaseUrl;

  public AdminLinkAlerts(
      UserRepository users,
      AccountSecurityNotifier notifier,
      @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.users = Objects.requireNonNull(users, "users");
    this.notifier = Objects.requireNonNull(notifier, "notifier");
    this.appBaseUrl = Objects.requireNonNull(appBaseUrl, "appBaseUrl");
  }

  /** {@code replacedDigits} is the previously linked phone when this link replaced it. */
  public void linked(Bot bot, String phoneDigits, Optional<String> replacedDigits, Instant at) {
    String phone = mask(phoneDigits);
    String when = when(bot, at);
    String settings = settingsUrl(bot);
    if (EmailReplyAlerts.isEnglish(bot)) {
      send(bot, "WhatsApp admin access linked — " + bot.name(),
          "The WhatsApp number " + phone + " became the admin line of " + bot.name()
              + " on " + when + "."
              + replacedDigits.map(d -> " It replaces " + mask(d) + ".").orElse("")
              + "\n\nThat number can read your customers' conversations and use the admin"
              + " agent's tools, including your mailbox if one is connected."
              + "\n\nIf this wasn't you, unlink it now at " + settings
              + " (Integrations → WhatsApp admin access) and change the password of this bot's"
              + " notification mailbox: the link was confirmed from it.");
      return;
    }
    send(bot, "Acceso admin por WhatsApp vinculado — " + bot.name(),
        "El número de WhatsApp " + phone + " es la línea de administración de " + bot.name()
            + " desde el " + when + "."
            + replacedDigits.map(d -> " Sustituye a " + mask(d) + ".").orElse("")
            + "\n\nDesde ese número se pueden leer las conversaciones de tus clientes y usar las"
            + " herramientas del agente de administración, incluido tu correo si lo tienes"
            + " conectado."
            + "\n\nSi no has sido tú, desvincúlalo ya en " + settings
            + " (Integraciones → Acceso admin por WhatsApp) y cambia la contraseña del email de"
            + " notificaciones de este bot: la vinculación se confirmó desde ese buzón.");
  }

  public void unlinked(Bot bot, String phoneDigits, Instant at) {
    String phone = mask(phoneDigits);
    String when = when(bot, at);
    if (EmailReplyAlerts.isEnglish(bot)) {
      send(bot, "WhatsApp admin access unlinked — " + bot.name(),
          "The WhatsApp number " + phone + " stopped being the admin line of " + bot.name()
              + " on " + when + "."
              + "\n\nIf this wasn't you, someone is signed in to your ExpressAi dashboard:"
              + " sign out everywhere and secure the account you log in with.");
      return;
    }
    send(bot, "Acceso admin por WhatsApp desvinculado — " + bot.name(),
        "El número de WhatsApp " + phone + " dejó de ser la línea de administración de "
            + bot.name() + " el " + when + "."
            + "\n\nSi no has sido tú, alguien ha entrado en tu panel de ExpressAi: cierra todas"
            + " las sesiones y protege la cuenta con la que inicias sesión.");
  }

  private void send(Bot bot, String subject, String body) {
    try {
      Optional<String> to = users.findById(bot.ownerId()).map(User::email).map(Email::value);
      if (to.isEmpty()) {
        log.warning("[admin-link] no owner account for bot " + bot.id().value()
            + " — security alert not sent");
        return;
      }
      notifier.send(to.get(), subject, body);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING,
          "[admin-link] security alert email failed for bot " + bot.id().value(), ex);
    }
  }

  private String settingsUrl(Bot bot) {
    return appBaseUrl + "/dashboard/bots/" + bot.id().value() + "/settings";
  }

  private static String when(Bot bot, Instant at) {
    return WHEN.format(at.atZone(bot.zone())) + " (" + bot.zone().getId() + ")";
  }

  private static String mask(String digits) {
    int keep = Math.min(3, digits.length());
    return "•".repeat(digits.length() - keep) + digits.substring(digits.length() - keep);
  }
}
