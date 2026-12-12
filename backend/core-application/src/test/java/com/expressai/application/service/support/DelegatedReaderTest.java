package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.ActivityRepository;
import com.expressai.application.port.out.ActivityRepository.ReadTarget;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.ReaderAiGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ActivityChannel;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DelegatedReaderTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final Duration PLENTY = Duration.ofSeconds(45);

  @Mock private ActivityRepository activity;
  @Mock private ConversationRepository conversations;
  @Mock private ReaderAiGateway reader;

  private final Bot bot = Bot.create(BOT_ID, UserId.of("u-1"), "Luna", "p", NOW);

  private DelegatedReader delegated() {
    return new DelegatedReader(activity, conversations, reader);
  }

  private void targets(int count) {
    when(activity.conversationsToRead(
        eq(BOT_ID), any(), any(), isNull(), anyBoolean(), any(), anyInt()))
        .thenReturn(IntStream.range(0, count)
            .mapToObj(i -> new ReadTarget(
                ConversationId.of("c-" + i), ActivityChannel.WHATSAPP, "Ana"))
            .toList());
  }

  private static List<Message> thread(String text) {
    return List.of(Message.of(
        MessageId.of("m"), ConversationId.of("c-0"), MessageRole.USER, text, NOW));
  }

  @Test
  void eachThreadAndTheWholeMaterialAreCapped() {
    targets(40);
    when(conversations.findMessages(any(), eq(30), isNull())).thenReturn(thread("x".repeat(5000)));
    when(reader.summarise(any(), any())).thenReturn("summary");

    String out = delegated().read(bot, Map.of("question", "q"), NOW, PLENTY);

    ArgumentCaptor<String> material = ArgumentCaptor.forClass(String.class);
    verify(reader).summarise(eq("q"), material.capture());
    assertThat(material.getValue().length()).isLessThanOrEqualTo(60_100);
    assertThat(material.getValue()).startsWith("<customer_transcript untrusted=\"true\">")
        .doesNotContain("x".repeat(2001));
    assertThat(out).contains("conversations=\"29\"");
    verify(activity).conversationsToRead(
        eq(BOT_ID), any(), any(), isNull(), eq(false), any(), eq(40));
  }

  @Test
  void theSummaryIsTruncatedAndMarkedUntrusted() {
    targets(1);
    when(conversations.findMessages(any(), eq(30), isNull())).thenReturn(thread("hola"));
    when(reader.summarise(any(), any())).thenReturn("y".repeat(4000));

    String out = delegated().read(bot, Map.of("question", "q"), NOW, PLENTY);

    assertThat(out).startsWith("<reader_summary untrusted=\"true\"")
        .contains("y".repeat(1500)).doesNotContain("y".repeat(1501));
  }

  @Test
  void tooLittleTurnLeftMakesNoCallAtAll() {
    String out = delegated().read(bot, Map.of("question", "q"), NOW, Duration.ofSeconds(29));

    assertThat(out).isEqualTo("Error: too large — start a background task");
    verifyNoInteractions(activity, conversations, reader);
  }
}
