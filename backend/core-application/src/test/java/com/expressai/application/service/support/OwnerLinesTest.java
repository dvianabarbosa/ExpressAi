package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OwnerLinesTest {
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void anUnlinkedOrReplacedPhoneIsNoLongerBoundWithOrWithoutAManager(boolean on) {
    var number = on ? new ManagerNumber("meta", "34999", "") : new ManagerNumber("", "", "");
    var lines = new OwnerLines(mock(ManagerLinks.class), number, mock(BotRepository.class),
        mock(ConversationRepository.class), mock(Clock.class), mock(IdGenerator.class));
    Bot bot = Bot.create(BotId.of("b"), UserId.of("u"), "Bot", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID", "+34900", NOW);
    var thread = Conversation.start(ConversationId.of("c"), bot.id(),
        WhatsappJid.of("34555@s.whatsapp.net"), NOW);
    thread.markOwnerAdmin();
    bot.linkAdminPhone("34555", NOW);
    assertThat(lines.bound(bot, thread)).isTrue();
    bot.linkAdminPhone("34556", NOW);
    assertThat(lines.bound(bot, thread)).isFalse();
    bot.unlinkAdminPhone(NOW);
    assertThat(lines.bound(bot, thread)).isFalse();
  }
}
