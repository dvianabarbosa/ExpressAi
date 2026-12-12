package com.expressai.application.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.MessageMediaType;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class BurstTailTest {

  private static final ConversationId CONV = ConversationId.of("c-1");
  private static final Instant T0 = Instant.parse("2026-08-22T10:00:00Z");

  private static Message msg(String id, MessageRole role, String content, int secondsIn) {
    return Message.of(MessageId.of(id), CONV, role, content, T0.plusSeconds(secondsIn));
  }

  private static Message image(String id, int secondsIn) {
    return Message.withMedia(
        MessageId.of(id), CONV, MessageRole.USER, "[Imagen]", T0.plusSeconds(secondsIn),
        false, MessageMediaType.IMAGE, "image/jpeg", null, "s3/key/" + id);
  }

  @Test
  void joinsConsecutiveUserTextWithNewlines() {
    BurstTail.Turn turn = BurstTail.split(List.of(
        msg("m1", MessageRole.ASSISTANT, "¿En qué te ayudo?", 0),
        msg("m2", MessageRole.USER, "hola", 10),
        msg("m3", MessageRole.USER, "buenos dias", 11)));

    assertThat(turn.text()).isEqualTo("hola\nbuenos dias");
    assertThat(turn.historyForAi()).extracting(m -> m.id().value()).containsExactly("m1");
  }

  @Test
  void keepsMediaBubblesInHistoryAndUsesOnlyTheTextAsTheTurn() {
    BurstTail.Turn turn = BurstTail.split(List.of(
        image("m1", 0),
        image("m2", 1),
        msg("m3", MessageRole.USER, "esto lo teneis?", 2)));

    assertThat(turn.text()).isEqualTo("esto lo teneis?");
    assertThat(turn.historyForAi()).extracting(m -> m.id().value()).containsExactly("m1", "m2");
  }

  @Test
  void aLoneImageKeepsItsPlaceholderAsTheTurnTextAndStaysInHistory() {
    BurstTail.Turn turn = BurstTail.split(List.of(image("m1", 0)));

    assertThat(turn.text()).isEqualTo("[Imagen]");
    assertThat(turn.historyForAi()).extracting(m -> m.id().value()).containsExactly("m1");
  }

  @Test
  void anAssistantReplyEndsTheTail() {
    BurstTail.Turn turn = BurstTail.split(List.of(
        msg("m1", MessageRole.USER, "hola", 0),
        msg("m2", MessageRole.ASSISTANT, "¡Hola!", 1)));

    assertThat(turn.text()).isNull();
  }

  /** The owner answered by hand from the WhatsApp Business app. The bot must not answer on top. */
  @Test
  void anOwnerReplyAlsoEndsTheTail() {
    BurstTail.Turn turn = BurstTail.split(List.of(
        msg("m1", MessageRole.USER, "hola", 0),
        msg("m2", MessageRole.OWNER, "ahora te atiendo", 1)));

    assertThat(turn.text()).isNull();
  }

  @Test
  void emptyHistoryHasNoTurn() {
    assertThat(BurstTail.split(List.of()).text()).isNull();
  }

  /** {@code consumedThrough} is what the reply is stamped from, so it must be the NEWEST instant
   *  in the tail — every message behind it has to end up sorting before the reply, or it gets
   *  answered a second time. */
  @Test
  void consumedThroughIsTheNewestInstantInTheTail() {
    BurstTail.Turn turn = BurstTail.split(List.of(
        msg("m1", MessageRole.ASSISTANT, "¿En qué te ayudo?", 0),
        msg("m2", MessageRole.USER, "quiero pedir", 10),
        image("m3", 11),
        msg("m4", MessageRole.USER, "2 marmitas", 12)));

    assertThat(turn.consumedThrough()).isEqualTo(T0.plusSeconds(12));
  }

  @Test
  void consumedThroughIsNullWhenThereIsNoTurnToRun() {
    BurstTail.Turn turn = BurstTail.split(List.of(
        msg("m1", MessageRole.USER, "hola", 0),
        msg("m2", MessageRole.ASSISTANT, "¡Hola!", 1)));

    assertThat(turn.consumedThrough()).isNull();
  }

  /** History comes back ordered by {@code createdAt} alone and Postgres' sort is not stable, so
   *  two rows sharing an instant can arrive either way round. The deterministic paths stamp their
   *  reply with the same {@code now} as the bubble they answer, so an unlucky sort puts that
   *  bubble after its own reply — and counting it as tail would have the bot answer a catalog pick
   *  or a referral code a second time with a full LLM turn. A tie means answered. */
  @Test
  void aUserMessageTiedWithTheReplyThatClosedTheTailIsTreatedAsAnswered() {
    BurstTail.Turn turn = BurstTail.split(List.of(
        msg("m1", MessageRole.ASSISTANT, "Pedido registrado", 5),
        msg("m2", MessageRole.USER, "MENU_LUNES", 5)));

    assertThat(turn.text()).isNull();
    assertThat(turn.historyForAi()).extracting(m -> m.id().value()).containsExactly("m1", "m2");
  }

  /** ...but only the tied ones are trimmed. Anything that genuinely arrived later is still a turn
   *  the bot owes the customer. */
  @Test
  void aLaterMessageSurvivesTheTieTrimAlongsideATiedOne() {
    BurstTail.Turn turn = BurstTail.split(List.of(
        msg("m1", MessageRole.ASSISTANT, "Pedido registrado", 5),
        msg("m2", MessageRole.USER, "MENU_LUNES", 5),
        msg("m3", MessageRole.USER, "y una de postre", 9)));

    assertThat(turn.text()).isEqualTo("y una de postre");
    assertThat(turn.consumedThrough()).isEqualTo(T0.plusSeconds(9));
  }
}
