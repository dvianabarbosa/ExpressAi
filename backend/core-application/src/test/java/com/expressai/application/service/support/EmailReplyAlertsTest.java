package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.OwnerSentEmail;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** F4: the reply-alert copy — free-form text AND WhatsApp template params alike — must never
 *  hand Meta an empty, newline-bearing, or oversized string. Meta rejects an empty/malformed
 *  template param, and that rejection used to arrive AFTER the row was marked notified, so the
 *  alert was silently consumed and never delivered. */
class EmailReplyAlertsTest {

  private static final Instant NOW = Instant.parse("2026-09-01T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final ConversationId CONV_ID = ConversationId.of("conv-1");

  private static Bot bot(String language) {
    Bot bot = Bot.create(BOT_ID, UserId.of("owner-1"), "Ana", "personality", NOW.minusSeconds(1_000_000));
    if (!"es".equals(language)) {
      bot.setLanguage(language, NOW.minusSeconds(1_000_000));
    }
    return bot;
  }

  private static OwnerSentEmail withReply(String replyFrom, String replySubject) {
    OwnerSentEmail email = new OwnerSentEmail(
        "<msg-1>", BOT_ID, CONV_ID, "prospect@x.com", "Propuesta", NOW.minusSeconds(3600));
    email.markReplied(replyFrom, replySubject, NOW);
    return email;
  }

  @Test
  void sanitizeReturnsEmptyForNullOrBlankInput() {
    assertThat(EmailReplyAlerts.sanitize(null)).isEmpty();
    assertThat(EmailReplyAlerts.sanitize("")).isEmpty();
    assertThat(EmailReplyAlerts.sanitize("   ")).isEmpty();
  }

  @Test
  void sanitizeStripsControlCharactersIncludingNewlinesAndTabs() {
    assertThat(EmailReplyAlerts.sanitize("line one\nline two\ttabbed"))
        .isEqualTo("line one line two tabbed");
  }

  @Test
  void sanitizeCollapsesFourOrMoreConsecutiveSpacesToOne() {
    assertThat(EmailReplyAlerts.sanitize("a    b")).isEqualTo("a b");
    assertThat(EmailReplyAlerts.sanitize("a          b")).isEqualTo("a b");
  }

  @Test
  void sanitizeTruncatesToTwoHundredChars() {
    String raw = "x".repeat(250);
    String sanitized = EmailReplyAlerts.sanitize(raw);
    assertThat(sanitized).hasSize(200);
    assertThat(sanitized).isEqualTo("x".repeat(200));
  }

  @Test
  void replyFromFallsBackToLocalizedPlaceholderWhenEmpty() {
    OwnerSentEmail email = withReply("", "Re: algo");
    assertThat(EmailReplyAlerts.replyFrom(bot("es"), email)).isEqualTo("(remitente desconocido)");
    assertThat(EmailReplyAlerts.replyFrom(bot("en"), email)).isEqualTo("(unknown sender)");
  }

  @Test
  void replySubjectFallsBackToLocalizedPlaceholderWhenEmpty() {
    OwnerSentEmail email = withReply("cliente@x.com", "");
    assertThat(EmailReplyAlerts.replySubject(bot("es"), email)).isEqualTo("(sin asunto)");
    assertThat(EmailReplyAlerts.replySubject(bot("en"), email)).isEqualTo("(no subject)");
  }

  @Test
  void replySubjectSanitizesWhitespaceRunsFromARealHeader() {
    OwnerSentEmail email = withReply("cliente@x.com", "Re:\n\tPropuesta   final");
    assertThat(EmailReplyAlerts.replySubject(bot("es"), email)).isEqualTo("Re: Propuesta final");
  }

  @Test
  void alertTextUsesTheSameSanitizedPlaceholderAsTheTemplateParams() {
    OwnerSentEmail email = withReply("", "");
    assertThat(EmailReplyAlerts.alertText(bot("es"), email))
        .isEqualTo("📬 (remitente desconocido) ha respondido al email \"(sin asunto)\". "
            + "Escríbeme y te la leo.");
  }
}
