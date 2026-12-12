package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.GetBroadcastReportUseCase.Report;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Broadcast;
import com.expressai.domain.entity.BroadcastRecipient;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.BroadcastRecipientId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GetBroadcastReportServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-03T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private BroadcastRepository broadcasts;
  private ConversationRepository conversations;
  private GetBroadcastReportService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    broadcasts = mock(BroadcastRepository.class);
    conversations = mock(ConversationRepository.class);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(Bot.create(BOT_ID, OWNER, "Bot", "p", NOW)));
    when(conversations.findById(any())).thenReturn(Optional.empty());
    service = new GetBroadcastReportService(bots, broadcasts, conversations);
  }

  private Broadcast broadcastWithStatuses(MessageDeliveryStatus... statuses) {
    BroadcastId id = BroadcastId.of("bc_1");
    List<BroadcastRecipient> recipients = new java.util.ArrayList<>();
    int i = 0;
    for (MessageDeliveryStatus s : statuses) {
      i++;
      recipients.add(BroadcastRecipient.rehydrate(
          BroadcastRecipientId.of("r_" + i), id, ConversationId.of("c_" + i),
          WhatsappJid.of("3460000000" + i + "@s.whatsapp.net"), MessageId.of("m_" + i),
          NOW, "wamid_" + i, s, s == MessageDeliveryStatus.FAILED ? "blocked" : null));
    }
    return Broadcast.rehydrate(id, BOT_ID, "promo", "es", List.of(), List.of(), NOW, recipients);
  }

  @Test
  void reportAggregatesTotalsAndRows() {
    Broadcast b = broadcastWithStatuses(
        MessageDeliveryStatus.READ, MessageDeliveryStatus.DELIVERED,
        MessageDeliveryStatus.SENT, MessageDeliveryStatus.FAILED);
    when(broadcasts.findById(BroadcastId.of("bc_1"))).thenReturn(Optional.of(b));

    Report report = service.report(OWNER, BOT_ID, BroadcastId.of("bc_1"));

    assertThat(report.total()).isEqualTo(4);
    assertThat(report.read()).isEqualTo(1);
    assertThat(report.delivered()).isEqualTo(1);
    assertThat(report.sent()).isEqualTo(1);
    assertThat(report.failed()).isEqualTo(1);
    assertThat(report.recipients()).hasSize(4);
    assertThat(report.recipients())
        .anySatisfy(r -> assertThat(r.failureReason()).isEqualTo("blocked"));
  }

  @Test
  void rejectsNonOwner() {
    assertThatThrownBy(() -> service.list(UserId.of("intruder"), BOT_ID))
        .isInstanceOf(BotOwnershipException.class);
  }
}
