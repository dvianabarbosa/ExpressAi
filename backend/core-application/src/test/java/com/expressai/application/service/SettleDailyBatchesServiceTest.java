package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SettleDailyBatchesUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyOrderBatchRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderBatch;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderBatchId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SettleDailyBatchesServiceTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Madrid");
  // 10:01 Madrid (summer = UTC+2), just past a 10:00 cutoff ⇒ settle today (the 2nd).
  private static final Instant AFTER_CUTOFF = Instant.parse("2026-06-02T08:01:00Z");
  private static final LocalDate TODAY = LocalDate.parse("2026-06-02");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final ConversationId CONVO = ConversationId.of("c_1");

  private BotRepository bots;
  private DailyOrderPledgeRepository pledges;
  private DailyOrderBatchRepository batches;
  private ConversationRepository conversations;
  private WhatsappGateway whatsapp;
  private Clock clock;
  private SettleDailyBatchesService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    pledges = mock(DailyOrderPledgeRepository.class);
    batches = mock(DailyOrderBatchRepository.class);
    conversations = mock(ConversationRepository.class);
    whatsapp = mock(WhatsappGateway.class);
    clock = mock(Clock.class);
    AtomicInteger seq = new AtomicInteger();
    IdGenerator ids = () -> "id_" + seq.incrementAndGet();
    when(batches.save(any())).thenAnswer(i -> i.getArgument(0));
    when(conversations.save(any())).thenAnswer(i -> i.getArgument(0));
    when(whatsapp.sendText(anyString(), any(), anyString())).thenReturn("wamid_1");
    service = new SettleDailyBatchesService(
        bots, pledges, mock(com.expressai.application.port.out.DailyManualOrderRepository.class),
        batches, conversations,
        new ConversationMessenger(whatsapp, mock(InstagramGateway.class)), ids, clock, ZONE);
  }

  private Bot bot() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u_1"), "Casa Ejemplo", "friendly", AFTER_CUTOFF);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", AFTER_CUTOFF);
    bot.configureOrderCutoff(true, 10, 0, "Europe/Madrid", AFTER_CUTOFF);
    bot.configureBatchPreorder(true, 10, AFTER_CUTOFF);
    return bot;
  }

  private Conversation convo() {
    return Conversation.start(CONVO, BOT_ID, WhatsappJid.of("34999111@s.whatsapp.net"), AFTER_CUTOFF);
  }

  private DailyOrderPledge pledge(int qty) {
    return DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_1"), BOT_ID, CONVO, TODAY, qty, AFTER_CUTOFF);
  }

  @Test
  void opensKitchenAndNotifiesWhenMinimumReached() {
    when(clock.now()).thenReturn(AFTER_CUTOFF);
    when(bots.findAllWithBatchPreorderEnabled()).thenReturn(List.of(bot()));
    when(batches.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(Optional.empty());
    when(pledges.sumRationsByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(11);
    when(pledges.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(List.of(pledge(2)));
    when(conversations.findById(CONVO)).thenReturn(Optional.of(convo()));

    Result result = service.run();

    assertThat(result.batchesSettled()).isEqualTo(1);
    assertThat(result.notificationsSent()).isEqualTo(1);

    ArgumentCaptor<DailyOrderBatch> saved = ArgumentCaptor.forClass(DailyOrderBatch.class);
    verify(batches).save(saved.capture());
    assertThat(saved.getValue().opened()).isTrue();
    assertThat(saved.getValue().serviceDate()).isEqualTo(TODAY);

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue().toLowerCase()).contains("confirmada");
  }

  @Test
  void cancelsAndNotifiesWhenBelowMinimum() {
    when(clock.now()).thenReturn(AFTER_CUTOFF);
    when(bots.findAllWithBatchPreorderEnabled()).thenReturn(List.of(bot()));
    when(batches.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(Optional.empty());
    when(pledges.sumRationsByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(5);
    when(pledges.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(List.of(pledge(2)));
    when(conversations.findById(CONVO)).thenReturn(Optional.of(convo()));

    Result result = service.run();

    ArgumentCaptor<DailyOrderBatch> saved = ArgumentCaptor.forClass(DailyOrderBatch.class);
    verify(batches).save(saved.capture());
    assertThat(saved.getValue().opened()).isFalse();

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(anyString(), any(), sent.capture());
    assertThat(sent.getValue().toLowerCase()).contains("mínimo");
    assertThat(result.notificationsSent()).isEqualTo(1);
  }

  @Test
  void skipsWhenAlreadySettled() {
    when(clock.now()).thenReturn(AFTER_CUTOFF);
    when(bots.findAllWithBatchPreorderEnabled()).thenReturn(List.of(bot()));
    when(batches.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(Optional.of(
        DailyOrderBatch.rehydrate(
            DailyOrderBatchId.of("ba_1"), BOT_ID, TODAY, 11, 10, true, false, null,
            AFTER_CUTOFF)));

    Result result = service.run();

    assertThat(result.batchesSettled()).isZero();
    verify(batches, never()).save(any());
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
  }

  @Test
  void prepayDayBelowMinimumWithPaidOrdersAwaitsOwnerDecisionSilently() {
    Bot bot = bot();
    bot.configureBatchPrepay(true, 1000L, 200L, AFTER_CUTOFF);
    DailyOrderPledge paid = pledge(2);
    paid.recordPayment(2, AFTER_CUTOFF);
    when(clock.now()).thenReturn(AFTER_CUTOFF);
    when(bots.findAllWithBatchPreorderEnabled()).thenReturn(List.of(bot));
    when(batches.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(Optional.empty());
    when(pledges.sumPaidRationsByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(2);
    when(pledges.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(List.of(paid));

    Result result = service.run();

    // Settled as pending — the owner rules cook-or-cancel; NO customer hears anything yet.
    assertThat(result.batchesSettled()).isEqualTo(1);
    assertThat(result.notificationsSent()).isZero();
    ArgumentCaptor<DailyOrderBatch> saved = ArgumentCaptor.forClass(DailyOrderBatch.class);
    verify(batches).save(saved.capture());
    assertThat(saved.getValue().decisionPending()).isTrue();
    assertThat(saved.getValue().opened()).isFalse();
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
  }

  @Test
  void prepayDayBelowMinimumWithNoPaidOrdersAutoClosesWithoutRefundTalk() {
    Bot bot = bot();
    bot.configureBatchPrepay(true, 1000L, 200L, AFTER_CUTOFF);
    when(clock.now()).thenReturn(AFTER_CUTOFF);
    when(bots.findAllWithBatchPreorderEnabled()).thenReturn(List.of(bot));
    when(batches.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(Optional.empty());
    when(pledges.sumPaidRationsByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(0);
    when(pledges.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(List.of(pledge(2)));
    when(conversations.findById(CONVO)).thenReturn(Optional.of(convo()));

    service.run();

    ArgumentCaptor<DailyOrderBatch> saved = ArgumentCaptor.forClass(DailyOrderBatch.class);
    verify(batches).save(saved.capture());
    assertThat(saved.getValue().decisionPending()).isFalse();
    assertThat(saved.getValue().opened()).isFalse();
    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(anyString(), any(), sent.capture());
    // Nothing was paid, so the message must not promise any refund.
    assertThat(sent.getValue().toLowerCase()).doesNotContain("devolver");
    assertThat(sent.getValue().toLowerCase()).doesNotContain("devoluci");
  }

  @Test
  void beforeCutoffSettlesYesterday() {
    // 09:00 Madrid = 07:00 UTC, before the 10:00 cutoff ⇒ the day to settle is yesterday (the 1st).
    Instant beforeCutoff = Instant.parse("2026-06-02T07:00:00Z");
    LocalDate yesterday = LocalDate.parse("2026-06-01");
    when(clock.now()).thenReturn(beforeCutoff);
    when(bots.findAllWithBatchPreorderEnabled()).thenReturn(List.of(bot()));
    when(batches.findByBotIdAndServiceDate(BOT_ID, yesterday)).thenReturn(Optional.empty());
    when(pledges.sumRationsByBotIdAndServiceDate(BOT_ID, yesterday)).thenReturn(0);
    when(pledges.findByBotIdAndServiceDate(BOT_ID, yesterday)).thenReturn(List.of());

    service.run();

    verify(batches, never()).findByBotIdAndServiceDate(BOT_ID, TODAY);
    ArgumentCaptor<DailyOrderBatch> saved = ArgumentCaptor.forClass(DailyOrderBatch.class);
    verify(batches).save(saved.capture());
    assertThat(saved.getValue().serviceDate()).isEqualTo(yesterday);
    assertThat(saved.getValue().opened()).isFalse();
  }
}
