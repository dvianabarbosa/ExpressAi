package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.catalog.BotCatalogProducts;
import com.expressai.application.catalog.CatalogProductCache;
import com.expressai.application.port.in.CreateOrderCheckoutUseCase;
import com.expressai.application.port.in.CreateOrderCheckoutUseCase.Item;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.PaymentItemRepository;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.application.port.out.StripeGateway;
import com.expressai.application.port.out.StripeGateway.CheckoutSessionResult;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.enums.PaymentStatus;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.PaymentId;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CatalogAssetData;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CreateOrderCheckoutServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-06T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final ConversationId CONVERSATION_ID = ConversationId.of("c_1");
  private static final String SKU = "lentejas-7f3a";
  private static final UserId OWNER_ID = UserId.of("u_1");
  private static final String META_CATALOG_ID = "cat-1";

  private BotRepository bots;
  private BotAssetRepository assets;
  private MetaCatalogGateway metaGateway;
  private BotCatalogProducts catalogProducts;
  private PaymentRepository payments;
  private PaymentItemRepository paymentItems;
  private ConversationRepository conversations;
  private StripeConnectedAccountRepository accounts;
  private StripeGateway stripe;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    assets = mock(BotAssetRepository.class);
    metaGateway = mock(MetaCatalogGateway.class);
    // BotCatalogProducts/CatalogProductCache are concrete classes Mockito can't mock on this
    // toolchain (Java 25 + Byte Buddy) — build the real thing over mocked BotAssetRepository and
    // MetaCatalogGateway instead, wired through the bot's CATALOG asset the same way production
    // does.
    Clock cacheClock = () -> NOW;
    catalogProducts = new BotCatalogProducts(assets, new CatalogProductCache(metaGateway, cacheClock));
    payments = new InMemoryPaymentRepository();
    paymentItems = mock(PaymentItemRepository.class);
    conversations = mock(ConversationRepository.class);
    accounts = mock(StripeConnectedAccountRepository.class);
    stripe = mock(StripeGateway.class);

    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(conversation()));

    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(BotAsset.createCatalog(
        BotAssetId.of("ba_1"), BOT_ID, OWNER_ID, "Menú",
        new CatalogAssetData(MetaCatalogId.of(META_CATALOG_ID), "biz", CatalogOrigin.CREATED, null),
        NOW)));
    when(metaGateway.listProducts(META_CATALOG_ID)).thenReturn(List.of(
        new CatalogProduct("m1", SKU, "Lentejas", null, "EUR", 900L, null, true, 5, null)));

    when(accounts.findByUserId(OWNER_ID)).thenReturn(Optional.of(
        StripeConnectedAccount.connect(
            OWNER_ID, StripeAccountId.of("acct_1"), "read_write", false, NOW)));

    when(stripe.createCheckoutSession(
        any(), any(), any(), any(), any(), any(), any(), any(), any()))
        .thenReturn(new CheckoutSessionResult("cs_1", "https://checkout.stripe.com/c/pay/test"));
  }

  private Bot bot() {
    return Bot.create(BOT_ID, OWNER_ID, "Casa Ejemplo", "friendly", NOW);
  }

  private Conversation conversation() {
    return Conversation.start(
        CONVERSATION_ID, BOT_ID, WhatsappJid.of("34999111111@s.whatsapp.net"), NOW);
  }

  private CreateOrderCheckoutUseCase.Command command(List<Item> items) {
    return new CreateOrderCheckoutUseCase.Command(BOT_ID, CONVERSATION_ID, items);
  }

  private CreateOrderCheckoutService service() {
    return new CreateOrderCheckoutService(
        bots, catalogProducts, payments, paymentItems, conversations, accounts, stripe,
        () -> "pay_1", () -> NOW, (b, t, d) -> {}, "https://app.example");
  }

  /** Same wiring, but the operator has no Stripe Connect link — every checkout is refused. */
  private CreateOrderCheckoutService serviceWithNoStripe() {
    StripeConnectedAccountRepository noAccounts = mock(StripeConnectedAccountRepository.class);
    when(noAccounts.findByUserId(any())).thenReturn(Optional.empty());
    return new CreateOrderCheckoutService(
        bots, catalogProducts, payments, paymentItems, conversations, noAccounts, stripe,
        () -> "pay_2", () -> NOW, (b, t, d) -> {}, "https://app.example");
  }

  @Test
  void createDetailed_returns_the_url_and_the_payment_id_it_minted() {
    var result = service().createDetailed(command(List.of(new Item(SKU, 2))));

    assertThat(result).isPresent();
    // Our short redirect URL, not Stripe's raw one — see CreateOrderCheckoutService's doc comment
    // on why (LLMs/messaging apps strip the #fid… fragment Stripe needs).
    assertThat(result.get().url()).isEqualTo("https://app.example/c/pay_1");
    assertThat(result.get().paymentId()).isNotNull();

    // the id must be the row that was actually saved, not a fresh one
    Payment saved = payments.findById(result.get().paymentId()).orElseThrow();
    assertThat(saved.status()).isEqualTo(PaymentStatus.PENDING);
  }

  @Test
  void create_still_returns_just_the_url_for_existing_callers() {
    var url = service().create(command(List.of(new Item(SKU, 2))));

    assertThat(url).contains("https://app.example/c/pay_1");
  }

  @Test
  void a_refused_checkout_returns_empty_from_both_methods() {
    var cmd = command(List.of());
    assertThat(serviceWithNoStripe().createDetailed(cmd)).isEmpty();
    assertThat(serviceWithNoStripe().create(cmd)).isEmpty();
  }

  @Test
  void refusesUnknownOutOfStockOrUnderStockedItems() {
    when(metaGateway.listProducts(META_CATALOG_ID)).thenReturn(List.of(
        new CatalogProduct("m2", "oos", "Gone", null, "EUR", 100L, null, false, null, null),
        new CatalogProduct("m3", "low", "Low", null, "EUR", 100L, null, true, 1, null)));

    assertThat(service().create(command(List.of(new Item("nope", 1))))).isEmpty();
    assertThat(service().create(command(List.of(new Item("oos", 1))))).isEmpty();
    assertThat(service().create(command(List.of(new Item("low", 2))))).isEmpty();
    verify(stripe, never()).createCheckoutSession(any(), any(), any(), any(), any(), any(), any(), any(), any());
  }

  @Test
  void snapshotsLineItemsByRetailerId() {
    service().createDetailed(command(List.of(new Item(SKU, 2))));

    ArgumentCaptor<List<PaymentItemRepository.PaymentItem>> items = ArgumentCaptor.forClass(List.class);
    verify(paymentItems).saveAll(any(), items.capture());
    assertThat(items.getValue()).containsExactly(
        new PaymentItemRepository.PaymentItem(SKU, 2, 900L, "EUR", "Lentejas"));
  }

  // --- fulfilment-pinned shipping options (I1) -------------------------------------------------
  // The delivery fee rides as a Stripe shipping option. Left open, the customer picks — and the
  // free pickup option is listed first, so it is preselected. A channel that already quoted a
  // total aloud cannot leave that open: the DELIVERY order gets paid without the fee, or the
  // PICKUP order gets paid with it. Neither is recoverable — there is no refund capability.

  /** Rebuilds the fixture bot with a configured delivery fee (the only bot state that produces
   *  shipping options at all). */
  private void botWithDeliveryFee(long feeMinor) {
    Bot bot = bot();
    bot.configureBatchPrepay(false, null, feeMinor, NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
  }

  private List<StripeGateway.ShippingOption> capturedShippingOptions() {
    ArgumentCaptor<List<StripeGateway.ShippingOption>> captor = ArgumentCaptor.forClass(List.class);
    verify(stripe).createCheckoutSession(
        any(), any(), any(), captor.capture(), any(), any(), any(), any(), any());
    return captor.getValue();
  }

  @Test
  void a_delivery_order_offers_exactly_one_option_the_fee_so_it_cannot_be_skipped() {
    botWithDeliveryFee(300L);

    service().createDetailed(new CreateOrderCheckoutUseCase.Command(
        BOT_ID, CONVERSATION_ID,
        List.of(new Item(SKU, 1)),
        CreateOrderCheckoutUseCase.Fulfilment.DELIVERY));

    List<StripeGateway.ShippingOption> options = capturedShippingOptions();
    assertThat(options).hasSize(1);
    assertThat(options.get(0).amountMinor()).isEqualTo(300L);
    assertThat(options.get(0).displayName()).contains("domicilio");
  }

  @Test
  void a_pickup_order_offers_no_option_so_the_delivery_fee_can_never_be_added() {
    botWithDeliveryFee(300L);

    service().createDetailed(new CreateOrderCheckoutUseCase.Command(
        BOT_ID, CONVERSATION_ID,
        List.of(new Item(SKU, 1)),
        CreateOrderCheckoutUseCase.Fulfilment.PICKUP));

    // Empty, not "a free pickup option": any shipping option makes Stripe collect a delivery
    // address (StripeGatewayImpl), which a pickup order has none of and nothing downstream reads.
    assertThat(capturedShippingOptions()).isEmpty();
  }

  @Test
  void the_chat_channel_still_gets_both_options_and_picks_on_the_page() {
    botWithDeliveryFee(300L);

    // No fulfilment supplied — the chat channel's shape, unchanged by this fix.
    service().createDetailed(command(List.of(new Item(SKU, 1))));

    List<StripeGateway.ShippingOption> options = capturedShippingOptions();
    assertThat(options).hasSize(2);
    assertThat(options.get(0).amountMinor()).isZero();  // pickup first = preselected
    assertThat(options.get(1).amountMinor()).isEqualTo(300L);
  }

  /** Minimal in-memory stand-in — this test needs a real read-your-write round trip
   *  (createDetailed's returned id must resolve back to the saved PENDING row), which a bare
   *  Mockito mock can't give us without stubbing the exact thing under test. */
  private static final class InMemoryPaymentRepository implements PaymentRepository {
    private final Map<String, Payment> store = new HashMap<>();

    @Override
    public Optional<Payment> findById(PaymentId id) {
      return Optional.ofNullable(store.get(id.value()));
    }

    @Override
    public List<Payment> findByConversation(ConversationId conversationId) {
      return List.of();
    }

    @Override
    public List<Payment> findByOwner(UserId ownerId) {
      return List.of();
    }

    @Override
    public List<Payment> findByBotId(BotId botId) {
      return List.of();
    }

    @Override
    public List<Payment> findCompletedByDailyOrderPledgeId(DailyOrderPledgeId pledgeId) {
      return List.of();
    }

    @Override
    public boolean existsByBotAssetId(BotAssetId botAssetId) {
      return false;
    }

    @Override
    public Payment save(Payment payment) {
      store.put(payment.id().value(), payment);
      return payment;
    }
  }
}
