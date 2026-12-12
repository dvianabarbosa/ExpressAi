package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.service.support.OwnerThreads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.Connection;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AnnounceChannelServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

  @Mock private ConversationRepository conversations;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;
  @Mock private OwnerThreadMessenger messenger;

  private final Bot bot = Bot.create(BotId.of("b-1"), UserId.of("u-1"), "Luna", "p", NOW);
  private final Conversation thread = Conversation.startDashboard(
      ConversationId.of("c-1"), BotId.of("b-1"), WhatsappJid.ofDashboard("b-1"), NOW);
  private AnnounceChannelService service;

  @BeforeEach
  void setUp() {
    service = new AnnounceChannelService(
        new OwnerThreads(conversations, ids, clock), messenger, clock);
    when(conversations.findByBotIdAndJid(any(), any())).thenReturn(Optional.of(thread));
    when(clock.now()).thenReturn(NOW);
  }

  @Test
  void postsTheFixedLineAsAProactiveMessage() {
    service.announce(bot, ConversationChannel.INSTAGRAM);

    verify(messenger).post(bot, thread, "Ya estoy trabajando en tu Instagram.", NOW, true);
  }

  @Test
  void googleLineNamesOnlyWhatWasConnected() {
    service.announce(bot, Set.of(Connection.GOOGLE_CALENDAR));
    verify(messenger).post(bot, thread, "Ya puedo usar tu calendario.", NOW, true);

    service.announce(bot, Set.of(Connection.GOOGLE_CALENDAR, Connection.GMAIL));
    verify(messenger).post(bot, thread,
        "Ya puedo usar tu calendario y enviar correos desde tu Gmail.", NOW, true);

    service.announce(bot, Set.of(Connection.GMAIL));
    verify(messenger).post(bot, thread, "Ya puedo enviar correos desde tu Gmail.", NOW, true);
  }

  @Test
  void aFailingPostNeverReachesTheCaller() {
    doThrow(new IllegalStateException("db down"))
        .when(messenger).post(bot, thread, "Ya estoy trabajando en tu WhatsApp.", NOW, true);

    assertThatCode(() -> service.announce(bot, ConversationChannel.WHATSAPP))
        .doesNotThrowAnyException();
  }
}
