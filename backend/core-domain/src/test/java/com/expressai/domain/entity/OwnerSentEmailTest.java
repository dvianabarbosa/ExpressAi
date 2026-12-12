package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class OwnerSentEmailTest {

  private static final Instant SENT_AT = Instant.parse("2026-09-01T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final ConversationId CONVERSATION_ID = ConversationId.of("c-1");

  private static OwnerSentEmail newEmail() {
    return new OwnerSentEmail(
        "msg-1", BOT_ID, CONVERSATION_ID, "prospect@example.com", "Hola", SENT_AT);
  }

  @Test
  void ctorRejectsBlankMessageId() {
    assertThatThrownBy(() -> new OwnerSentEmail(
        " ", BOT_ID, CONVERSATION_ID, "prospect@example.com", "Hola", SENT_AT))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void ctorRejectsNullMessageId() {
    assertThatThrownBy(() -> new OwnerSentEmail(
        null, BOT_ID, CONVERSATION_ID, "prospect@example.com", "Hola", SENT_AT))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void isNotRepliedOrNotifiedOnCreation() {
    OwnerSentEmail email = newEmail();

    assertThat(email.isReplied()).isFalse();
    assertThat(email.isNotified()).isFalse();
    assertThat(email.repliedAt()).isEmpty();
    assertThat(email.replyFrom()).isEmpty();
    assertThat(email.replySubject()).isEmpty();
    assertThat(email.notifiedAt()).isEmpty();
  }

  @Test
  void markRepliedSetsReplyFields() {
    OwnerSentEmail email = newEmail();
    Instant repliedAt = SENT_AT.plusSeconds(3600);

    email.markReplied("prospect@example.com", "Re: Hola", repliedAt);

    assertThat(email.isReplied()).isTrue();
    assertThat(email.repliedAt()).contains(repliedAt);
    assertThat(email.replyFrom()).contains("prospect@example.com");
    assertThat(email.replySubject()).contains("Re: Hola");
  }

  @Test
  void markRepliedIsFirstWinsIdempotent() {
    OwnerSentEmail email = newEmail();
    Instant firstReplyAt = SENT_AT.plusSeconds(3600);
    email.markReplied("prospect@example.com", "Re: Hola", firstReplyAt);

    email.markReplied("someone-else@example.com", "Re: Re: Hola", firstReplyAt.plusSeconds(60));

    assertThat(email.repliedAt()).contains(firstReplyAt);
    assertThat(email.replyFrom()).contains("prospect@example.com");
    assertThat(email.replySubject()).contains("Re: Hola");
  }

  @Test
  void markNotifiedStampsNotifiedAt() {
    OwnerSentEmail email = newEmail();
    Instant notifiedAt = SENT_AT.plusSeconds(7200);

    email.markNotified(notifiedAt);

    assertThat(email.isNotified()).isTrue();
    assertThat(email.notifiedAt()).contains(notifiedAt);
  }

  /** F5: two independent readers (the worker tick and the ingest flush) can both see the same
   *  unnotified row before either persists. First-wins keeps a second in-memory markNotified call
   *  from silently overwriting the first notifiedAt with a later timestamp — the persistence-level
   *  claim ({@code OwnerSentEmailRepository.tryMarkNotified}) is what actually prevents the double
   *  send, but the domain invariant must hold too. */
  @Test
  void markNotifiedIsFirstWinsIdempotent() {
    OwnerSentEmail email = newEmail();
    Instant firstNotifiedAt = SENT_AT.plusSeconds(7200);
    email.markNotified(firstNotifiedAt);

    email.markNotified(firstNotifiedAt.plusSeconds(60));

    assertThat(email.notifiedAt()).contains(firstNotifiedAt);
  }

  @Test
  void rehydrateRestoresAllFields() {
    Instant repliedAt = SENT_AT.plusSeconds(3600);
    Instant notifiedAt = SENT_AT.plusSeconds(7200);

    OwnerSentEmail email = OwnerSentEmail.rehydrate(
        "msg-1", BOT_ID, CONVERSATION_ID, "prospect@example.com", "Hola", SENT_AT,
        repliedAt, "prospect@example.com", "Re: Hola", notifiedAt);

    assertThat(email.messageId()).isEqualTo("msg-1");
    assertThat(email.botId()).isEqualTo(BOT_ID);
    assertThat(email.conversationId()).isEqualTo(CONVERSATION_ID);
    assertThat(email.toAddress()).isEqualTo("prospect@example.com");
    assertThat(email.subject()).isEqualTo("Hola");
    assertThat(email.sentAt()).isEqualTo(SENT_AT);
    assertThat(email.repliedAt()).contains(repliedAt);
    assertThat(email.replyFrom()).contains("prospect@example.com");
    assertThat(email.replySubject()).contains("Re: Hola");
    assertThat(email.notifiedAt()).contains(notifiedAt);
    assertThat(email.isReplied()).isTrue();
    assertThat(email.isNotified()).isTrue();
  }

  @Test
  void rehydrateWithoutReplyOrNotificationLeavesThemEmpty() {
    OwnerSentEmail email = OwnerSentEmail.rehydrate(
        "msg-1", BOT_ID, CONVERSATION_ID, "prospect@example.com", "Hola", SENT_AT,
        null, null, null, null);

    assertThat(email.isReplied()).isFalse();
    assertThat(email.isNotified()).isFalse();
  }
}
