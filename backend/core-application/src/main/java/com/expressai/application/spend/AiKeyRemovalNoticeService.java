package com.expressai.application.spend;

import com.expressai.application.port.out.AiKeyRemovalNotices;
import com.expressai.application.port.out.AiKeyRemovalNotices.Pending;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.OwnerSpendNotifier;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Tells each owner who had an AI provider key stored that it was deleted and should be revoked in
 *  the provider's console (spec credential-storage). One email per owner, claim then send: a
 *  failed send keeps the claim, like the cap emails, because one lost email beats repeated ones.
 *  Without platform mail nothing is claimed, so the rows wait for an instance that can send. */
public final class AiKeyRemovalNoticeService {

  private static final Logger log = System.getLogger(AiKeyRemovalNoticeService.class.getName());

  private final AiKeyRemovalNotices notices;
  private final OwnerSpendNotifier notifier;
  private final Clock clock;
  private final boolean mailEnabled;
  private final Consumer<String> warn;

  public AiKeyRemovalNoticeService(AiKeyRemovalNotices notices, OwnerSpendNotifier notifier,
      Clock clock, boolean mailEnabled) {
    this(notices, notifier, clock, mailEnabled, message -> log.log(Level.WARNING, message));
  }

  AiKeyRemovalNoticeService(AiKeyRemovalNotices notices, OwnerSpendNotifier notifier,
      Clock clock, boolean mailEnabled, Consumer<String> warn) {
    this.notices = Objects.requireNonNull(notices, "notices");
    this.notifier = Objects.requireNonNull(notifier, "notifier");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.mailEnabled = mailEnabled;
    this.warn = Objects.requireNonNull(warn, "warn");
  }

  /** Sends the pending emails, once each. Returns how many went out. */
  public int notifyPending() {
    if (!mailEnabled) {
      return 0;
    }
    int sent = 0;
    for (Pending pending : notices.unnotified()) {
      if (pending.email() == null || pending.email().isBlank()
          || !notices.claim(pending.userId(), clock.now())) {
        continue;
      }
      try {
        notifier.send(pending.email(), subject(pending), body(pending));
        sent++;
      } catch (RuntimeException ex) {
        // The claim stays: a lost email beats one every tick.
        log.log(Level.WARNING, "[ai-key-removal] removal email to " + pending.userId() + " not sent: "
            + ex.getMessage());
      }
    }
    return sent;
  }

  /** Logs one WARN when owners are waiting for an email this instance cannot send. */
  public void warnIfUndeliverable() {
    if (mailEnabled) {
      return;
    }
    int waiting = notices.unnotified().size();
    if (waiting > 0) {
      warn.accept("[ai-key-removal] " + waiting + " owner(s) had an AI key stored that was deleted, "
          + "and platform email is off (MAIL_FROM unset): they have not been told to revoke it. "
          + "They are emailed once platform email is configured.");
    }
  }

  private static boolean english(Pending pending) {
    return "en".equals(pending.language());
  }

  private static String subject(Pending pending) {
    return english(pending)
        ? "We deleted the AI key you saved in ExpressAi: revoke it"
        : "Hemos eliminado la clave de IA que guardaste en ExpressAi: revócala";
  }

  private static String body(Pending pending) {
    boolean english = english(pending);
    String names = pending.providers().stream().map(AiKeyRemovalNoticeService::name)
        .collect(Collectors.joining(", "));
    String consoles = pending.providers().stream()
        .map(provider -> "- " + name(provider) + ": " + console(provider))
        .collect(Collectors.joining("\n"));
    return english
        ? "ExpressAi no longer stores AI provider keys. The key(s) you saved for " + names
            + " have been deleted from our database, and your assistants now run on the AI "
            + "allowance of your plan.\n\n"
            + "To be safe, revoke the key(s) in the provider's console. Anyone holding a copy "
            + "could still use them until you do:\n" + consoles + "\n\n— The ExpressAi team"
        : "ExpressAi ya no guarda claves de proveedores de IA. La(s) clave(s) que guardaste de "
            + names + " se han eliminado de nuestra base de datos, y tus asistentes funcionan "
            + "ahora con la asignación de IA de tu plan.\n\n"
            + "Por seguridad, revoca la(s) clave(s) en la consola del proveedor. Quien tenga una "
            + "copia podría seguir usándolas hasta que lo hagas:\n" + consoles
            + "\n\n— El equipo de ExpressAi";
  }

  private static String name(String provider) {
    return switch (provider.toUpperCase(Locale.ROOT)) {
      case "ANTHROPIC" -> "Anthropic";
      case "OPENAI" -> "OpenAI";
      case "GEMINI" -> "Gemini";
      default -> provider;
    };
  }

  private static String console(String provider) {
    return switch (provider.toUpperCase(Locale.ROOT)) {
      case "ANTHROPIC" -> "https://console.anthropic.com/settings/keys";
      case "OPENAI" -> "https://platform.openai.com/api-keys";
      case "GEMINI" -> "https://aistudio.google.com/app/apikey";
      default -> "your provider's console";
    };
  }
}
