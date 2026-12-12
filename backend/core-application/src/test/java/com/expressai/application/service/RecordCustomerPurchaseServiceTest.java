package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.RecordCustomerPurchaseUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RecordCustomerPurchaseServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-07T12:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final UserId OWNER = UserId.of("u-1");
  private static final ConversationId CONV = ConversationId.of("c1");

  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private Clock clock;

  private RecordCustomerPurchaseService service;

  @BeforeEach
  void setUp() {
    service = new RecordCustomerPurchaseService(conversations, bots, clock, (b, t, d) -> {});
  }

  @Test
  void firstDeliveryMakesCustomerNoLongerFirstTime() {
    Conversation conv = Conversation.start(
        CONV, BOT_ID, WhatsappJid.of("34600000001@s.whatsapp.net"), NOW.minusSeconds(1000));
    assertThat(conv.isFirstTimeBuyer()).isTrue();
    when(conversations.findById(CONV)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(
        Optional.of(Bot.create(BOT_ID, OWNER, "Ana", "p", NOW.minusSeconds(1000))));
    when(clock.now()).thenReturn(NOW);
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Conversation result = service.record(new Command(OWNER, CONV));

    assertThat(result.completedOrderCount()).isEqualTo(1);
    assertThat(result.isFirstTimeBuyer()).isFalse();
    assertThat(result.firstOrderAt()).contains(NOW);
    verify(conversations).save(conv);
  }
}
