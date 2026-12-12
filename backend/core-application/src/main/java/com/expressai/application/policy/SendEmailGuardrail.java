package com.expressai.application.policy;

import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.valuetype.Email;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Pre-flight guardrail for outbound email tool calls. Mirrors {@code lib/guardrails.ts}
 *  in the MVP. */
@Component
public class SendEmailGuardrail {

  static final String NAMESPACE = "send_email";
  static final int MAX_PER_DAY = 20;
  static final int MAX_SUBJECT_LEN = 200;
  static final int MAX_BODY_LEN = 10_000;

  private static final Pattern EMAIL_RE = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

  private final RateLimitCounter counter;

  public SendEmailGuardrail(RateLimitCounter counter) {
    this.counter = Objects.requireNonNull(counter, "counter");
  }

  public GuardrailResult validate(Bot bot, SendEmailArgs args) {
    return validate(bot, args, false);
  }

  /**
   * {@code ownerInitiated} — spec 2026-08-29 §4: the allowlist exists to stop a CUSTOMER
   * steering the bot into spamming arbitrary addresses; the authenticated owner is the
   * principal it protects, so their sends skip the recipient checks but keep the daily cap
   * and length limits.
   */
  public GuardrailResult validate(Bot bot, SendEmailArgs args, boolean ownerInitiated) {
    String to = args.to() == null ? "" : args.to().trim().toLowerCase();
    String subject = args.subject() == null ? "" : args.subject();
    String body = args.body() == null ? "" : args.body();

    if (to.isEmpty() || !EMAIL_RE.matcher(to).matches()) {
      return GuardrailResult.deny("Invalid recipient address");
    }

    if (!ownerInitiated) {
      Set<String> allowed = new LinkedHashSet<>();
      bot.notificationEmail().ifPresent(e -> allowed.add(e.value()));
      for (Email e : bot.emailAllowlist()) {
        allowed.add(e.value());
      }
      if (allowed.isEmpty()) {
        return GuardrailResult.deny(
            "No notification email or allowlist configured — bot owner must set at least one"
                + " recipient in settings");
      }
      if (!allowed.contains(to)) {
        return GuardrailResult.deny(
            "Recipient \"" + to + "\" is not in the allowlist — only pre-approved addresses can"
                + " receive emails");
      }
    }

    if (subject.length() > MAX_SUBJECT_LEN) {
      return GuardrailResult.deny("Subject exceeds " + MAX_SUBJECT_LEN + " chars");
    }
    if (body.length() > MAX_BODY_LEN) {
      return GuardrailResult.deny("Body exceeds " + MAX_BODY_LEN + " chars");
    }

    String botId = bot.id().value();
    if (counter.peekToday(NAMESPACE, botId) >= MAX_PER_DAY) {
      return GuardrailResult.deny("Daily email limit reached (" + MAX_PER_DAY + "/day)");
    }

    counter.incrementToday(NAMESPACE, botId);
    return GuardrailResult.allow();
  }

  public record SendEmailArgs(String to, String subject, String body) {}
}
