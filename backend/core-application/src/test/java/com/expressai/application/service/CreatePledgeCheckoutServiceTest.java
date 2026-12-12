package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.CreatePledgeCheckoutUseCase.Command;
import com.expressai.application.port.in.CreatePledgeCheckoutUseCase.Result;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.application.port.out.ReferralDiscountRepository;
import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.application.port.out.StripeGateway;
import com.expressai.application.port.out.StripeGateway.CheckoutSessionResult;
import com.expressai.application.port.out.StripeGateway.LineItem;
import com.expressai.application.port.out.StripeGateway.ShippingOption;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CreatePledgeCheckoutServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-02T08:00:00Z");
  private static final LocalDate SERVICE_DATE = LocalDate.parse("2026-06-02");

  private PaymentRepository payments;
  private StripeConnectedAccountRepository accounts;
  private ReferralDiscountRepository referralDiscounts;
  private StripeGateway stripe;
  private CreatePledgeCheckoutService service;

  @BeforeEach
  void setUp() {
    payments = mock(PaymentRepository.class);
    accounts = mock(StripeConnectedAccountRepository.class);
    referralDiscounts = mock(ReferralDiscountRepository.class);
    stripe = mock(StripeGateway.class);
    service = new CreatePledgeCheckoutService(
        payments, accounts, referralDiscounts, stripe, () -> "pay_1", () -> NOW, (b, t, d) -> {},
        "https://app.example");
  }

  private Bot prepayBot() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Casa Ejemplo", "friendly", NOW);
    bot.configureBatchPreorder(true, 10, NOW);
    bot.configureBatchPrepay(true, 1000L, 200L, NOW);
    bot.setCheckoutPaymentMethods(List.of("bizum"), NOW);
    return bot;
  }

  @Test
  @SuppressWarnings("unchecked")
  void mintsBizumOnlySessionWithRationPriceAndFulfilmentChoices() {
    Bot bot = prepayBot();
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    DailyOrderPledge pledge = DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_1"), bot.id(), convo.id(), SERVICE_DATE, 2, NOW);
    when(accounts.findByUserId(bot.ownerId())).thenReturn(Optional.of(
        StripeConnectedAccount.connect(
            bot.ownerId(), StripeAccountId.of("acct_1"), "read_write", false, NOW)));
    when(stripe.createCheckoutSession(
        any(), anyList(), anyList(), anyList(), anyString(), anyString(), anyString(), any(),
        anyString()))
        .thenReturn(new CheckoutSessionResult("cs_1", "https://stripe.example/cs_1"));

    Optional<Result> result = service.create(new Command(bot, convo, pledge, 2));

    assertThat(result).isPresent();
    // 2 raciones × 10.00 € — the pickup base; the delivery fee is chosen on the Stripe page.
    assertThat(result.get().amountMinor()).isEqualTo(2000L);
    assertThat(result.get().url()).isEqualTo("https://app.example/c/pay_1");

    ArgumentCaptor<List<LineItem>> items = ArgumentCaptor.forClass(List.class);
    ArgumentCaptor<List<String>> methods = ArgumentCaptor.forClass(List.class);
    ArgumentCaptor<List<ShippingOption>> shipping = ArgumentCaptor.forClass(List.class);
    ArgumentCaptor<Map<String, String>> metadata = ArgumentCaptor.forClass(Map.class);
    verify(stripe).createCheckoutSession(
        any(), items.capture(), methods.capture(), shipping.capture(), anyString(), anyString(),
        anyString(), metadata.capture(), org.mockito.ArgumentMatchers.eq("es"));

    assertThat(methods.getValue()).containsExactly("bizum");
    assertThat(items.getValue()).hasSize(1);
    assertThat(items.getValue().get(0).dynamicPrice().unitAmountMinor()).isEqualTo(1000L);
    assertThat(items.getValue().get(0).quantity()).isEqualTo(2);
    // Pickup (free) is first ⇒ preselected; home delivery carries the 2 € fee.
    assertThat(shipping.getValue()).hasSize(2);
    assertThat(shipping.getValue().get(0).amountMinor()).isZero();
    assertThat(shipping.getValue().get(1).amountMinor()).isEqualTo(200L);
    assertThat(metadata.getValue()).containsEntry("purpose", "batch_pledge");
    assertThat(metadata.getValue()).containsEntry("pledge_id", "pl_1");
    assertThat(metadata.getValue()).containsEntry("pledge_rations", "2");
    verify(payments).save(any());
  }

  @Test
  @SuppressWarnings("unchecked")
  void usesThePerDishPriceForTheServiceDateOverTheFlatPrice() {
    Bot bot = prepayBot(); // flat 10.00 €
    // SERVICE_DATE (2026-06-02) is a Tuesday; that weekday's dish is priced at 12.00 €.
    bot.setDailyReminderPrices(
        Map.of(java.time.DayOfWeek.TUESDAY, 1200L), Map.of(), NOW);
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    DailyOrderPledge pledge = DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_1"), bot.id(), convo.id(), SERVICE_DATE, 2, NOW);
    when(accounts.findByUserId(bot.ownerId())).thenReturn(Optional.of(
        StripeConnectedAccount.connect(
            bot.ownerId(), StripeAccountId.of("acct_1"), "read_write", false, NOW)));
    when(stripe.createCheckoutSession(
        any(), anyList(), anyList(), anyList(), anyString(), anyString(), anyString(), any(),
        anyString()))
        .thenReturn(new CheckoutSessionResult("cs_1", "https://stripe.example/cs_1"));

    Optional<Result> result = service.create(new Command(bot, convo, pledge, 2));

    assertThat(result).isPresent();
    // 2 raciones × 12.00 € (per-dish), not the 10.00 € flat price.
    assertThat(result.get().amountMinor()).isEqualTo(2400L);
    ArgumentCaptor<List<LineItem>> items = ArgumentCaptor.forClass(List.class);
    verify(stripe).createCheckoutSession(
        any(), items.capture(), anyList(), anyList(), anyString(), anyString(), anyString(),
        any(), anyString());
    assertThat(items.getValue().get(0).dynamicPrice().unitAmountMinor()).isEqualTo(1200L);
  }

  @Test
  @SuppressWarnings("unchecked")
  void bakesPendingReferralDiscountIntoTheLinkPrice() {
    Bot bot = prepayBot();
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    DailyOrderPledge pledge = DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_1"), bot.id(), convo.id(), SERVICE_DATE, 2, NOW);
    when(accounts.findByUserId(bot.ownerId())).thenReturn(Optional.of(
        StripeConnectedAccount.connect(
            bot.ownerId(), StripeAccountId.of("acct_1"), "read_write", false, NOW)));
    when(referralDiscounts.findPendingByConversationId(convo.id())).thenReturn(Optional.of(
        com.expressai.domain.entity.ReferralDiscount.pending(
            com.expressai.domain.id.ReferralDiscountId.of("rd_1"), bot.id(), convo.id(), 10,
            com.expressai.domain.entity.ReferralDiscount.Reason.REFERRED_SIGNUP, "AMIGO", NOW)));
    when(stripe.createCheckoutSession(
        any(), anyList(), anyList(), anyList(), anyString(), anyString(), anyString(), any(),
        anyString()))
        .thenReturn(new CheckoutSessionResult("cs_1", "https://stripe.example/cs_1"));

    Optional<Result> result = service.create(new Command(bot, convo, pledge, 2));

    assertThat(result).isPresent();
    // 10% off the 10.00 € ración ⇒ 9.00 € each, 18.00 € for two.
    assertThat(result.get().amountMinor()).isEqualTo(1800L);
    assertThat(result.get().discountPercent()).isEqualTo(10);

    ArgumentCaptor<List<LineItem>> items = ArgumentCaptor.forClass(List.class);
    verify(stripe).createCheckoutSession(
        any(), items.capture(), anyList(), anyList(), anyString(), anyString(), anyString(),
        any(), anyString());
    assertThat(items.getValue().get(0).dynamicPrice().unitAmountMinor()).isEqualTo(900L);
    assertThat(items.getValue().get(0).dynamicPrice().productName()).contains("10%");
  }

  @Test
  void refusesWhenStripeConnectIsNotLinked() {
    Bot bot = prepayBot();
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    DailyOrderPledge pledge = DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_1"), bot.id(), convo.id(), SERVICE_DATE, 2, NOW);
    when(accounts.findByUserId(bot.ownerId())).thenReturn(Optional.empty());

    assertThat(service.create(new Command(bot, convo, pledge, 2))).isEmpty();
  }
}
