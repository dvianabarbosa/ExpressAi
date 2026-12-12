package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.CreatePledgeCheckoutUseCase;
import com.expressai.application.port.in.RegisterDailyOrderPledgeUseCase.Command;
import com.expressai.application.port.in.RegisterDailyOrderPledgeUseCase.PledgeResult;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RegisterDailyOrderPledgeServiceTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Madrid");
  // 08:31 in Madrid (summer = UTC+2) — before a 10:00 cutoff, so service date is "today" (the 2nd).
  private static final Instant NOW = Instant.parse("2026-06-02T06:31:00Z");
  private static final LocalDate TODAY = LocalDate.parse("2026-06-02");

  private DailyOrderPledgeRepository pledges;
  private ConversationRepository conversations;
  private CreatePledgeCheckoutUseCase pledgeCheckout;
  private WhatsappGateway whatsapp;
  private RegisterDailyOrderPledgeService service;

  @BeforeEach
  void setUp() {
    pledges = mock(DailyOrderPledgeRepository.class);
    conversations = mock(ConversationRepository.class);
    pledgeCheckout = mock(CreatePledgeCheckoutUseCase.class);
    whatsapp = mock(WhatsappGateway.class);
    AtomicInteger seq = new AtomicInteger();
    IdGenerator ids = () -> "id_" + seq.incrementAndGet();
    when(pledges.save(any())).thenAnswer(i -> i.getArgument(0));
    when(conversations.save(any())).thenAnswer(i -> i.getArgument(0));
    when(whatsapp.sendText(anyString(), any(), anyString())).thenReturn("wamid_1");
    service = new RegisterDailyOrderPledgeService(
        pledges, mock(com.expressai.application.port.out.DailyManualOrderRepository.class),
        conversations, pledgeCheckout,
        new ConversationMessenger(whatsapp, mock(InstagramGateway.class)), ids, ZONE);
  }

  private Bot botWithMin(int min) {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    bot.configureOrderCutoff(true, 10, 0, "Europe/Madrid", NOW);
    bot.configureBatchPreorder(true, min, NOW);
    return bot;
  }

  private Conversation convo() {
    return Conversation.start(
        ConversationId.of("c_1"), BotId.of("b_1"),
        WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
  }

  @Test
  void firstPledgeBelowMinimumRepliesWithRemaining() {
    Bot bot = botWithMin(10);
    when(pledges.findByBotIdAndConversationIdAndServiceDate(any(), any(), eq(TODAY)))
        .thenReturn(Optional.empty());
    when(pledges.sumRationsByBotIdAndServiceDate(any(), eq(TODAY))).thenReturn(2);

    PledgeResult result = service.register(new Command(bot, convo(), 2, NOW));

    assertThat(result.serviceDate()).isEqualTo(TODAY);
    assertThat(result.totalRations()).isEqualTo(2);
    assertThat(result.kitchenOpen()).isFalse();
    assertThat(result.justOpened()).isFalse();

    ArgumentCaptor<DailyOrderPledge> saved = ArgumentCaptor.forClass(DailyOrderPledge.class);
    verify(pledges).save(saved.capture());
    assertThat(saved.getValue().quantity()).isEqualTo(2);

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue()).contains("2/10");
  }

  @Test
  void reTapUpdatesExistingPledgeInsteadOfAdding() {
    Bot bot = botWithMin(10);
    DailyOrderPledge existing = DailyOrderPledge.create(
        com.expressai.domain.id.DailyOrderPledgeId.of("pl_1"),
        BotId.of("b_1"), ConversationId.of("c_1"), TODAY, 1, NOW);
    when(pledges.findByBotIdAndConversationIdAndServiceDate(any(), any(), eq(TODAY)))
        .thenReturn(Optional.of(existing));
    when(pledges.sumRationsByBotIdAndServiceDate(any(), eq(TODAY))).thenReturn(2);

    service.register(new Command(bot, convo(), 2, NOW.plusSeconds(60)));

    // The same row is updated to the new quantity; no second pledge is created.
    assertThat(existing.quantity()).isEqualTo(2);
    verify(pledges).save(existing);
  }

  @Test
  void crossingThresholdReportsKitchenJustOpened() {
    Bot bot = botWithMin(10);
    when(pledges.findByBotIdAndConversationIdAndServiceDate(any(), any(), eq(TODAY)))
        .thenReturn(Optional.empty());
    // Was 9 before this 2-ration pledge; now 11 ⇒ crosses 10.
    when(pledges.sumRationsByBotIdAndServiceDate(any(), eq(TODAY))).thenReturn(11);

    PledgeResult result = service.register(new Command(bot, convo(), 2, NOW));

    assertThat(result.kitchenOpen()).isTrue();
    assertThat(result.justOpened()).isTrue();
    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(anyString(), any(), sent.capture());
    assertThat(sent.getValue().toLowerCase()).contains("cocina");
  }

  @Test
  void pledgeAfterCutoffCountsTowardNextDay() {
    Bot bot = botWithMin(10);
    // 10:31 Madrid = 08:31 UTC, after the 10:00 cutoff ⇒ service date rolls to the 3rd.
    Instant afterCutoff = Instant.parse("2026-06-02T08:31:00Z");
    LocalDate tomorrow = LocalDate.parse("2026-06-03");
    when(pledges.findByBotIdAndConversationIdAndServiceDate(any(), any(), eq(tomorrow)))
        .thenReturn(Optional.empty());
    when(pledges.sumRationsByBotIdAndServiceDate(any(), eq(tomorrow))).thenReturn(1);

    PledgeResult result = service.register(new Command(bot, convo(), 1, afterCutoff));

    assertThat(result.serviceDate()).isEqualTo(tomorrow);
    verify(pledges, never()).sumRationsByBotIdAndServiceDate(any(), eq(TODAY));
  }

  // ── Pay-first (prepay) bots ────────────────────────────────────────────────

  private Bot prepayBot() {
    Bot bot = botWithMin(10);
    bot.configureBatchPrepay(true, 1000L, 200L, NOW);
    bot.setCheckoutPaymentMethods(java.util.List.of("bizum"), NOW);
    return bot;
  }

  @Test
  void prepayPledgeMintsCheckoutAndRepliesWithBizumLink() {
    Bot bot = prepayBot();
    when(pledges.findByBotIdAndConversationIdAndServiceDate(any(), any(), eq(TODAY)))
        .thenReturn(Optional.empty());
    // Paid tally is what counts — none paid yet even though this pledge was just recorded.
    when(pledges.sumPaidRationsByBotIdAndServiceDate(any(), eq(TODAY))).thenReturn(0);
    when(pledgeCheckout.create(any())).thenReturn(Optional.of(
        new CreatePledgeCheckoutUseCase.Result("https://pay.example/c/p1", 2000L, "EUR")));

    PledgeResult result = service.register(new Command(bot, convo(), 2, NOW));

    assertThat(result.prepayRequired()).isTrue();
    assertThat(result.paymentUrl()).isEqualTo("https://pay.example/c/p1");
    assertThat(result.amountDueMinor()).isEqualTo(2000L);
    assertThat(result.totalRations()).isZero();
    assertThat(result.kitchenOpen()).isFalse();
    // The pledged-quantity sum must NOT drive the tally on prepay bots.
    verify(pledges, never()).sumRationsByBotIdAndServiceDate(any(), any());

    ArgumentCaptor<CreatePledgeCheckoutUseCase.Command> checkout =
        ArgumentCaptor.forClass(CreatePledgeCheckoutUseCase.Command.class);
    verify(pledgeCheckout).create(checkout.capture());
    assertThat(checkout.getValue().rations()).isEqualTo(2);

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue()).contains("https://pay.example/c/p1");
    assertThat(sent.getValue()).contains("Bizum");
    assertThat(sent.getValue()).contains("20.00 €");
    // The delivery-fee choice happens on the payment page; the reply explains pickup vs +2 €.
    assertThat(sent.getValue()).contains("2.00 €");
    assertThat(sent.getValue()).contains("recogida");
    // Bizum is paid by typing your phone number on the Stripe page — the reply says so.
    assertThat(sent.getValue()).contains("tu número de teléfono");
  }

  @Test
  void prepayReplyExplainsTheReferralDiscountBakedIntoTheLink() {
    Bot bot = prepayBot();
    when(pledges.findByBotIdAndConversationIdAndServiceDate(any(), any(), eq(TODAY)))
        .thenReturn(Optional.empty());
    when(pledges.sumPaidRationsByBotIdAndServiceDate(any(), eq(TODAY))).thenReturn(0);
    when(pledgeCheckout.create(any())).thenReturn(Optional.of(
        new CreatePledgeCheckoutUseCase.Result("https://pay.example/c/p1", 1800L, "EUR", 10)));

    service.register(new Command(bot, convo(), 2, NOW));

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue()).contains("18.00 €");
    assertThat(sent.getValue()).contains("10% de descuento de referido");
  }

  @Test
  void prepayChargesOnlyTheUnpaidDeltaOnRepledge() {
    Bot bot = prepayBot();
    // Customer already paid 2; now raises the pledge to 5 → checkout for the 3 unpaid.
    DailyOrderPledge existing = DailyOrderPledge.rehydrate(
        com.expressai.domain.id.DailyOrderPledgeId.of("pl_1"),
        BotId.of("b_1"), ConversationId.of("c_1"), TODAY, 2, 2, NOW, NOW, NOW);
    when(pledges.findByBotIdAndConversationIdAndServiceDate(any(), any(), eq(TODAY)))
        .thenReturn(Optional.of(existing));
    when(pledges.sumPaidRationsByBotIdAndServiceDate(any(), eq(TODAY))).thenReturn(2);
    when(pledgeCheckout.create(any())).thenReturn(Optional.of(
        new CreatePledgeCheckoutUseCase.Result("https://pay.example/c/p2", 3000L, "EUR")));

    service.register(new Command(bot, convo(), 5, NOW.plusSeconds(60)));

    ArgumentCaptor<CreatePledgeCheckoutUseCase.Command> checkout =
        ArgumentCaptor.forClass(CreatePledgeCheckoutUseCase.Command.class);
    verify(pledgeCheckout).create(checkout.capture());
    assertThat(checkout.getValue().rations()).isEqualTo(3);
  }

  @Test
  void prepayCheckoutFailureKeepsPledgeAndWarnsCustomer() {
    Bot bot = prepayBot();
    when(pledges.findByBotIdAndConversationIdAndServiceDate(any(), any(), eq(TODAY)))
        .thenReturn(Optional.empty());
    when(pledges.sumPaidRationsByBotIdAndServiceDate(any(), eq(TODAY))).thenReturn(0);
    when(pledgeCheckout.create(any())).thenReturn(Optional.empty());

    PledgeResult result = service.register(new Command(bot, convo(), 1, NOW));

    assertThat(result.paymentLinkFailed()).isTrue();
    assertThat(result.paymentUrl()).isNull();
    verify(pledges).save(any());
    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(anyString(), any(), sent.capture());
    // No link in the message, and the no-pay-no-delivery rule is restated.
    assertThat(sent.getValue()).doesNotContain("http");
    assertThat(sent.getValue()).contains("Bizum");
  }
}
