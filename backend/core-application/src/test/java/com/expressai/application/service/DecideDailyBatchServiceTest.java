package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.DecideDailyBatchUseCase.Command;
import com.expressai.application.port.in.DecideDailyBatchUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyOrderBatchRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.StripeGateway;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderBatch;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.enums.PaymentStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderBatchId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.PaymentId;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DecideDailyBatchServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-02T08:30:00Z");
  private static final LocalDate TODAY = LocalDate.parse("2026-06-02");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final ConversationId CONVO = ConversationId.of("c_1");

  private BotRepository bots;
  private DailyOrderBatchRepository batches;
  private DailyOrderPledgeRepository pledges;
  private PaymentRepository payments;
  private StripeGateway stripe;
  private ConversationRepository conversations;
  private WhatsappGateway whatsapp;
  private DecideDailyBatchService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    batches = mock(DailyOrderBatchRepository.class);
    pledges = mock(DailyOrderPledgeRepository.class);
    payments = mock(PaymentRepository.class);
    stripe = mock(StripeGateway.class);
    conversations = mock(ConversationRepository.class);
    whatsapp = mock(WhatsappGateway.class);
    AtomicInteger seq = new AtomicInteger();
    IdGenerator ids = () -> "id_" + seq.incrementAndGet();
    Clock clock = () -> NOW;
    when(batches.save(any())).thenAnswer(i -> i.getArgument(0));
    when(payments.save(any())).thenAnswer(i -> i.getArgument(0));
    when(conversations.save(any())).thenAnswer(i -> i.getArgument(0));
    when(whatsapp.sendText(anyString(), any(), anyString())).thenReturn("wamid_1");
    service = new DecideDailyBatchService(
        bots, batches, pledges, payments, stripe, conversations,
        new ConversationMessenger(whatsapp, mock(InstagramGateway.class)), ids, clock, (b, t, d) -> {});
  }

  private Bot bot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    bot.configureBatchPreorder(true, 10, NOW);
    bot.configureBatchPrepay(true, 1000L, 200L, NOW);
    return bot;
  }

  private DailyOrderBatch pendingBatch() {
    return DailyOrderBatch.settlePendingDecision(
        DailyOrderBatchId.of("ba_1"), BOT_ID, TODAY, 6, 10, NOW);
  }

  private DailyOrderPledge paidPledge(int paid) {
    DailyOrderPledge pledge = DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_1"), BOT_ID, CONVO, TODAY, paid, NOW);
    pledge.recordPayment(paid, NOW);
    return pledge;
  }

  private Payment completedPayment() {
    Payment payment = Payment.startForCheckoutSession(
        PaymentId.of("pay_1"), BOT_ID, CONVO, OWNER, StripeAccountId.of("acct_1"), NOW);
    payment.markCheckoutSessionCreated("cs_1", "https://stripe/cs_1");
    payment.linkDailyOrderPledge(DailyOrderPledgeId.of("pl_1"));
    payment.markCompleted("cs_1", "pi_1", 2200L, "eur", NOW);
    return payment;
  }

  @Test
  void cookKeepsTheMoneyAndConfirmsPaidPledgers() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(batches.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(Optional.of(pendingBatch()));
    when(pledges.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(List.of(paidPledge(2)));
    when(conversations.findById(CONVO)).thenReturn(Optional.of(
        Conversation.start(CONVO, BOT_ID, WhatsappJid.of("34999111@s.whatsapp.net"), NOW)));

    Result result = service.decide(new Command(OWNER, BOT_ID, TODAY, true));

    assertThat(result.cooked()).isTrue();
    assertThat(result.notified()).isEqualTo(1);
    assertThat(result.refundsIssued()).isZero();
    verify(stripe, never()).refundPaymentIntent(any(), anyString());

    ArgumentCaptor<DailyOrderBatch> saved = ArgumentCaptor.forClass(DailyOrderBatch.class);
    verify(batches).save(saved.capture());
    assertThat(saved.getValue().opened()).isTrue();
    assertThat(saved.getValue().decisionPending()).isFalse();

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue()).contains("cocinar igualmente");
    assertThat(sent.getValue().toLowerCase()).doesNotContain("devoluci");
  }

  @Test
  void cancelRefundsEveryCompletedPaymentAndTellsTheCustomer() {
    Payment payment = completedPayment();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(batches.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(Optional.of(pendingBatch()));
    when(pledges.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(List.of(paidPledge(2)));
    when(payments.findCompletedByDailyOrderPledgeId(DailyOrderPledgeId.of("pl_1")))
        .thenReturn(List.of(payment));
    when(stripe.refundPaymentIntent(StripeAccountId.of("acct_1"), "pi_1")).thenReturn("re_1");
    when(conversations.findById(CONVO)).thenReturn(Optional.of(
        Conversation.start(CONVO, BOT_ID, WhatsappJid.of("34999111@s.whatsapp.net"), NOW)));

    Result result = service.decide(new Command(OWNER, BOT_ID, TODAY, false));

    assertThat(result.cooked()).isFalse();
    assertThat(result.refundsIssued()).isEqualTo(1);
    assertThat(result.refundsFailed()).isZero();
    assertThat(payment.status()).isEqualTo(PaymentStatus.REFUNDED);
    verify(stripe).refundPaymentIntent(StripeAccountId.of("acct_1"), "pi_1");

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue()).contains("devolución ÍNTEGRA");
  }

  @Test
  void cancelWithFailingRefundNeverClaimsMoneyWasReturned() {
    Payment payment = completedPayment();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(batches.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(Optional.of(pendingBatch()));
    when(pledges.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(List.of(paidPledge(2)));
    when(payments.findCompletedByDailyOrderPledgeId(DailyOrderPledgeId.of("pl_1")))
        .thenReturn(List.of(payment));
    when(stripe.refundPaymentIntent(any(), anyString()))
        .thenThrow(new RuntimeException("stripe down"));
    when(conversations.findById(CONVO)).thenReturn(Optional.of(
        Conversation.start(CONVO, BOT_ID, WhatsappJid.of("34999111@s.whatsapp.net"), NOW)));

    Result result = service.decide(new Command(OWNER, BOT_ID, TODAY, false));

    assertThat(result.refundsIssued()).isZero();
    assertThat(result.refundsFailed()).isEqualTo(1);
    assertThat(payment.status()).isEqualTo(PaymentStatus.COMPLETED);

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    // Softer wording — the refund did NOT go out, so the bot must not claim it did.
    assertThat(sent.getValue()).doesNotContain("hemos emitido");
    assertThat(sent.getValue()).contains("se devolverá");
  }

  @Test
  void refusesWhenNoDecisionIsPending() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(batches.findByBotIdAndServiceDate(BOT_ID, TODAY)).thenReturn(Optional.of(
        DailyOrderBatch.settle(
            DailyOrderBatchId.of("ba_1"), BOT_ID, TODAY, 11, 10, true, NOW)));

    assertThatThrownBy(() -> service.decide(new Command(OWNER, BOT_ID, TODAY, true)))
        .isInstanceOf(IllegalStateException.class);
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
  }
}
