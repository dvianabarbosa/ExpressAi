package com.expressai.application.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.policy.SendEmailGuardrail.SendEmailArgs;
import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SendEmailGuardrailTest {

  private static final Instant NOW = Instant.parse("2026-04-26T12:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final String NS = "send_email";

  @Mock private RateLimitCounter counter;
  private SendEmailGuardrail guardrail;

  @BeforeEach
  void setUp() {
    guardrail = new SendEmailGuardrail(counter);
  }

  private Bot botWith(Email notificationEmail, List<Email> allowlist) {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-1"), "Bot", "Friendly", NOW);
    if (notificationEmail != null) {
      bot.setNotificationEmail(notificationEmail, NOW);
    }
    bot.replaceEmailAllowlist(allowlist, NOW);
    return bot;
  }

  @Test
  void allowsWhenRecipientInAllowlistAndUnderLimit() {
    Bot bot = botWith(null, List.of(Email.of("ok@example.com")));
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(0L);

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("ok@example.com", "Hi", "Body"));

    assertThat(result.allowed()).isTrue();
    verify(counter).incrementToday(NS, BOT_ID.value());
  }

  @Test
  void deniesInvalidRecipientAddress() {
    Bot bot = botWith(null, List.of(Email.of("ok@example.com")));

    GuardrailResult result = guardrail.validate(bot, new SendEmailArgs("not-an-email", "s", "b"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("recipient");
    verify(counter, never()).incrementToday(eq(NS), eq(BOT_ID.value()));
  }

  @Test
  void deniesWhenNoNotificationEmailAndEmptyAllowlist() {
    Bot bot = botWith(null, List.of());

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("ok@example.com", "s", "b"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("No notification email");
    verify(counter, never()).incrementToday(eq(NS), eq(BOT_ID.value()));
  }

  @Test
  void deniesRecipientNotInAllowlistOrNotification() {
    Bot bot = botWith(Email.of("notif@example.com"), List.of(Email.of("ok@example.com")));

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("evil@example.com", "s", "b"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("not in the allowlist");
  }

  @Test
  void notificationEmailActsAsImplicitAllowlistEntry() {
    Bot bot = botWith(Email.of("notif@example.com"), List.of());
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(0L);

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("NOTIF@example.com", "s", "b"));

    assertThat(result.allowed()).isTrue();
  }

  @Test
  void recipientCheckIsCaseInsensitiveAndTrimmed() {
    Bot bot = botWith(null, List.of(Email.of("ok@example.com")));
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(0L);

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("  OK@Example.COM  ", "s", "b"));

    assertThat(result.allowed()).isTrue();
  }

  @Test
  void deniesSubjectOver200Chars() {
    Bot bot = botWith(null, List.of(Email.of("ok@example.com")));
    String longSubject = "x".repeat(201);

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("ok@example.com", longSubject, "b"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("Subject");
  }

  @Test
  void deniesBodyOver10kChars() {
    Bot bot = botWith(null, List.of(Email.of("ok@example.com")));
    String longBody = "x".repeat(10_001);

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("ok@example.com", "s", longBody));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("Body");
  }

  @Test
  void deniesWhenDailyLimitReached() {
    Bot bot = botWith(null, List.of(Email.of("ok@example.com")));
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(20L);

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("ok@example.com", "s", "b"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("Daily email limit");
    verify(counter, never()).incrementToday(eq(NS), eq(BOT_ID.value()));
  }

  @Test
  void allowsAtNineteenAndDeniesAtTwenty() {
    Bot bot = botWith(null, List.of(Email.of("ok@example.com")));
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(19L);

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("ok@example.com", "s", "b"));

    assertThat(result.allowed()).isTrue();
    verify(counter).incrementToday(NS, BOT_ID.value());
  }

  @Test
  void ownerInitiatedSkipsAllowlistButKeepsCapsAndCounter() {
    Bot bot = botWith(null, List.of());
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(0L);

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("anyone@anywhere.com", "s", "b"), true);

    assertThat(result.allowed()).isTrue();
    verify(counter).incrementToday(NS, BOT_ID.value());
  }

  @Test
  void ownerInitiatedStillDeniesOverDailyCap() {
    Bot bot = botWith(null, List.of());
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(20L);

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("anyone@anywhere.com", "s", "b"), true);

    assertThat(result.allowed()).isFalse();
    verify(counter, never()).incrementToday(eq(NS), eq(BOT_ID.value()));
  }

  @Test
  void ownerInitiatedStillValidatesRecipientFormat() {
    Bot bot = botWith(null, List.of());

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("not-an-email", "s", "b"), true);

    assertThat(result.allowed()).isFalse();
    verify(counter, never()).incrementToday(eq(NS), eq(BOT_ID.value()));
  }

  @Test
  void customerPathBehaviorUnchanged() {
    Bot bot = botWith(null, List.of(Email.of("ok@example.com")));

    GuardrailResult result = guardrail.validate(
        bot, new SendEmailArgs("evil@example.com", "s", "b"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("not in the allowlist");
    verify(counter, never()).incrementToday(eq(NS), eq(BOT_ID.value()));
  }
}
