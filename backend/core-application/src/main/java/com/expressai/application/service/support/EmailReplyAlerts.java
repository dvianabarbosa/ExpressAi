package com.expressai.application.service.support;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.OwnerSentEmail;
import java.util.Locale;

/** Shared owner-facing copy for an email-reply alert (spec 2026-09-01-owner-mailbox-reading).
 *
 *  <p>Two call sites deliver the exact same fact — "the owner's outbound email got a reply" —
 *  through two different code paths: {@code DetectEmailRepliesService}'s poll-and-deliver worker,
 *  and {@code IngestIncomingWhatsappMessageService}'s held-alert flush on the owner's next
 *  contact (Task 13, the guarantee that a held alert is never lost). The strings must stay
 *  byte-identical between the two, so they live in exactly one place rather than being
 *  duplicated and drifting. */
public final class EmailReplyAlerts {

  /** Meta rejects a template parameter that's empty, or that carries a newline/tab/4+ consecutive
   *  spaces. {@link #sanitize} is the one place that rule is enforced, and BOTH the free-form text
   *  (which doesn't need it, but must stay byte-identical to what the template path would render)
   *  and the template params run through it. */
  private static final int MAX_LEN = 200;

  private EmailReplyAlerts() {}

  public static String alertText(Bot bot, OwnerSentEmail email, boolean manager) {
    if (manager && "va".equalsIgnoreCase(bot.language())) {
      return "📬 " + replyFrom(bot, email) + " ha respost al correu «" + replySubject(bot, email)
          + "». Escriu-me i et llegiré la resposta.";
    }
    return alertText(bot, email);
  }

  public static String alertText(Bot bot, OwnerSentEmail email) {
    return isEnglish(bot)
        ? "📬 " + replyFrom(bot, email) + " replied to the email \"" + replySubject(bot, email)
            + "\". Message me and I'll read it to you."
        : "📬 " + replyFrom(bot, email) + " ha respondido al email \"" + replySubject(bot, email)
            + "\". Escríbeme y te la leo.";
  }

  /** The reply's {@code From} header, sanitized for both free-form text and template params.
   *  Falls back to a locale-appropriate placeholder when empty (e.g. the header was missing or
   *  was reduced to nothing by sanitization) — never an empty string, which Meta's template API
   *  rejects and which reads as broken in free-form text either way. */
  public static String replyFrom(Bot bot, OwnerSentEmail email) {
    String sanitized = sanitize(email.replyFrom().orElse(""));
    return sanitized.isEmpty()
        ? (isEnglish(bot) ? "(unknown sender)" : "(remitente desconocido)")
        : sanitized;
  }

  /** The reply's {@code Subject} header, sanitized the same way as {@link #replyFrom}. Emails
   *  routinely arrive with no Subject at all, which is exactly the empty-template-param case that
   *  used to make Meta reject the send AFTER the row was already marked notified — consuming the
   *  alert without ever delivering it. */
  public static String replySubject(Bot bot, OwnerSentEmail email) {
    String sanitized = sanitize(email.replySubject().orElse(""));
    return sanitized.isEmpty()
        ? (isEnglish(bot) ? "(no subject)" : "(sin asunto)")
        : sanitized;
  }

  /** Collapses whitespace runs to a single space, strips control characters (including
   *  newlines/tabs), trims, and caps at {@value #MAX_LEN} chars. Returns {@code ""} for a
   *  null/blank/entirely-control input — callers decide the placeholder, since it's
   *  locale-dependent. */
  static String sanitize(String raw) {
    if (raw == null) {
      return "";
    }
    // Whitespace runs — including newlines and tabs, which ARE whitespace — collapse to a single
    // space FIRST, so a "\n\t" boundary between two words survives as one space instead of being
    // deleted outright by the control-character strip below.
    String collapsedWhitespace = raw.replaceAll("\\s+", " ");
    StringBuilder noControls = new StringBuilder(collapsedWhitespace.length());
    collapsedWhitespace.codePoints()
        .filter(cp -> cp == ' ' || !Character.isISOControl(cp))
        .forEach(noControls::appendCodePoint);
    String trimmed = noControls.toString().trim();
    return trimmed.length() > MAX_LEN ? trimmed.substring(0, MAX_LEN) : trimmed;
  }

  public static boolean isEnglish(Bot bot) {
    return bot.language() != null
        && bot.language().toLowerCase(Locale.ROOT).startsWith("en");
  }
}
