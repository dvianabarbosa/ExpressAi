package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.catalog.BotCatalogProducts;
import com.expressai.application.catalog.CatalogProductCache;
import com.expressai.application.port.in.MarkReferralOrderCompletedUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyManualOrderRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailGateway;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.PaymentItemRepository;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.application.port.out.StripeGateway;
import com.expressai.application.port.out.StripeGateway.StripeEvent;
import com.expressai.application.port.out.StripeWebhookEventRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.PaymentId;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CatalogAssetData;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class HandleStripeWebhookEventServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-02T08:00:00Z");
  private static final LocalDate SERVICE_DATE = LocalDate.parse("2026-06-02");

  private StripeGateway gateway;
  private StripeWebhookEventRepository events;
  private PaymentRepository payments;
  private PaymentItemRepository paymentItems;
  private BotRepository bots;
  private BotAssetRepository assets;
  private MetaCatalogGateway meta;
  private BotCatalogProducts catalogProducts;
  private final List<BotId> invalidatedCatalogs = new ArrayList<>();
  private ConversationRepository conversations;
  private DailyOrderPledgeRepository pledges;
  private DailyManualOrderRepository manualOrders;
  private WhatsappGateway whatsapp;
  private IntegrationRepository integrations;
  private MailGateway mail;
  private GoogleOAuthClient googleOAuthClient;
  private HandleStripeWebhookEventService service;

  @BeforeEach
  void setUp() {
    gateway = mock(StripeGateway.class);
    events = mock(StripeWebhookEventRepository.class);
    payments = mock(PaymentRepository.class);
    paymentItems = mock(PaymentItemRepository.class);
    bots = mock(BotRepository.class);
    assets = mock(BotAssetRepository.class);
    meta = mock(MetaCatalogGateway.class);
    conversations = mock(ConversationRepository.class);
    pledges = mock(DailyOrderPledgeRepository.class);
    manualOrders = mock(DailyManualOrderRepository.class);
    whatsapp = mock(WhatsappGateway.class);
    integrations = mock(IntegrationRepository.class);
    mail = mock(MailGateway.class);
    googleOAuthClient = mock(GoogleOAuthClient.class);
    AtomicInteger seq = new AtomicInteger();
    IdGenerator ids = () -> "id_" + seq.incrementAndGet();
    Clock clock = () -> NOW;
    when(events.recordReceived(anyString(), anyString(), any())).thenReturn(true);
    when(paymentItems.findByPaymentId(any())).thenReturn(List.of());
    when(integrations.findByBotId(any())).thenReturn(List.of());
    when(pledges.save(any())).thenAnswer(i -> i.getArgument(0));
    when(conversations.save(any())).thenAnswer(i -> i.getArgument(0));
    // BotCatalogProducts/CatalogProductCache are concrete classes Mockito can't mock on this
    // toolchain (Java 25 + Byte Buddy) — build the real thing over the mocked assets/meta
    // gateway. Anonymously subclassed so the invalidate() test can observe it without needing a
    // mock verify on a concrete type.
    invalidatedCatalogs.clear();
    catalogProducts = new BotCatalogProducts(assets, new CatalogProductCache(meta, clock)) {
      @Override
      public void invalidate(BotId id) {
        invalidatedCatalogs.add(id);
        super.invalidate(id);
      }
    };
    service = new HandleStripeWebhookEventService(
        gateway, events, payments, paymentItems, bots,
        assets, catalogProducts,
        conversations, mock(StripeConnectedAccountRepository.class),
        pledges, manualOrders,
        meta,
        new ConversationMessenger(whatsapp, mock(InstagramGateway.class)),
        integrations, mail, googleOAuthClient,
        mock(MarkReferralOrderCompletedUseCase.class), ids, clock, (b, t, d) -> {});
  }

  @Test
  void pledgePrepaymentCompletionMarksPledgePaidAndConfirmsOverWhatsapp() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    bot.configureBatchPreorder(true, 10, NOW);
    bot.configureBatchPrepay(true, 1000L, 200L, NOW);
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    Payment payment = Payment.startForCheckoutSession(
        PaymentId.of("pay_1"), bot.id(), convo.id(), bot.ownerId(),
        StripeAccountId.of("acct_1"), NOW);
    DailyOrderPledge pledge = DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_1"), bot.id(), convo.id(), SERVICE_DATE, 2, NOW);

    when(payments.findById(PaymentId.of("pay_1"))).thenReturn(Optional.of(payment));
    when(bots.findById(bot.id())).thenReturn(Optional.of(bot));
    when(conversations.findById(convo.id())).thenReturn(Optional.of(convo));
    when(pledges.findById(DailyOrderPledgeId.of("pl_1"))).thenReturn(Optional.of(pledge));
    // This payment's 2 rations bring the paid tally to exactly the minimum → kitchen just opened.
    when(pledges.sumPaidRationsByBotIdAndServiceDate(bot.id(), SERVICE_DATE)).thenReturn(10);
    when(manualOrders.sumRationsByBotIdAndServiceDate(bot.id(), SERVICE_DATE)).thenReturn(0);
    when(gateway.verifyAndParseWebhook(anyString(), anyString())).thenReturn(Optional.of(
        new StripeEvent("evt_1", "checkout.session.completed", "acct_1", false, Map.of(
            "id", "cs_1",
            "client_reference_id", "pay_1",
            "payment_intent", "pi_1",
            "amount_total", 2200L,
            "currency", "eur",
            "shipping_cost", Map.of("amount_total", 200L),
            "metadata", Map.of(
                "purpose", "batch_pledge",
                "pledge_id", "pl_1",
                "pledge_rations", "2")))));

    service.handle("{}", "sig");

    assertThat(pledge.paidQuantity()).isEqualTo(2);
    assertThat(pledge.paidAt()).contains(NOW);
    verify(pledges).save(pledge);

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue()).contains("Pago recibido");
    assertThat(sent.getValue()).contains("10/10");
    // The pledge confirmation also states the euro total the customer was charged.
    assertThat(sent.getValue()).contains("Total: 22.00 €");
    // shipping_cost.amount_total > 0 ⇒ the customer chose home delivery on the payment page.
    assertThat(sent.getValue()).contains("entrega a domicilio");
  }

  @Test
  void pickupConfirmationNamesThePickupAddress() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    bot.configureBatchPreorder(true, 10, NOW);
    bot.configureBatchPrepay(true, 1000L, 200L, NOW);
    bot.setBatchPickupAddress("Calle Alicante, 18", NOW);
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    Payment payment = Payment.startForCheckoutSession(
        PaymentId.of("pay_1"), bot.id(), convo.id(), bot.ownerId(),
        StripeAccountId.of("acct_1"), NOW);
    DailyOrderPledge pledge = DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_1"), bot.id(), convo.id(), SERVICE_DATE, 2, NOW);

    when(payments.findById(PaymentId.of("pay_1"))).thenReturn(Optional.of(payment));
    when(bots.findById(bot.id())).thenReturn(Optional.of(bot));
    when(conversations.findById(convo.id())).thenReturn(Optional.of(convo));
    when(pledges.findById(DailyOrderPledgeId.of("pl_1"))).thenReturn(Optional.of(pledge));
    when(pledges.sumPaidRationsByBotIdAndServiceDate(bot.id(), SERVICE_DATE)).thenReturn(2);
    when(manualOrders.sumRationsByBotIdAndServiceDate(bot.id(), SERVICE_DATE)).thenReturn(0);
    when(gateway.verifyAndParseWebhook(anyString(), anyString())).thenReturn(Optional.of(
        new StripeEvent("evt_1", "checkout.session.completed", "acct_1", false, Map.of(
            "id", "cs_1",
            "client_reference_id", "pay_1",
            "payment_intent", "pi_1",
            "amount_total", 2000L,
            "currency", "eur",
            // 0 € shipping ⇒ pickup chosen on the payment page.
            "shipping_cost", Map.of("amount_total", 0L),
            "metadata", Map.of(
                "purpose", "batch_pledge",
                "pledge_id", "pl_1",
                "pledge_rations", "2")))));

    service.handle("{}", "sig");

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue()).contains("recoger en el local: Calle Alicante, 18");
  }

  @Test
  void extrasPickupConfirmationNamesThePickupAddress() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    bot.setBatchPickupAddress("Calle Alicante, 18", NOW);
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    Payment payment = Payment.startForCheckoutSession(
        PaymentId.of("pay_3"), bot.id(), convo.id(), bot.ownerId(),
        StripeAccountId.of("acct_1"), NOW);

    when(payments.findById(PaymentId.of("pay_3"))).thenReturn(Optional.of(payment));
    when(bots.findById(bot.id())).thenReturn(Optional.of(bot));
    when(conversations.findById(convo.id())).thenReturn(Optional.of(convo));
    when(gateway.verifyAndParseWebhook(anyString(), anyString())).thenReturn(Optional.of(
        new StripeEvent("evt_3", "checkout.session.completed", "acct_1", false, Map.of(
            "id", "cs_3",
            "client_reference_id", "pay_3",
            "amount_total", 1500L,
            "currency", "eur",
            // 0 € shipping ⇒ the customer chose pickup for their extras.
            "shipping_cost", Map.of("amount_total", 0L)))));

    service.handle("{}", "sig");

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue()).contains("Pago recibido");
    assertThat(sent.getValue()).contains("recoger en el local: Calle Alicante, 18");
  }

  @Test
  void nonPledgeCheckoutStillSendsGenericPaymentAck() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Shop", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    Payment payment = Payment.startForCheckoutSession(
        PaymentId.of("pay_2"), bot.id(), convo.id(), bot.ownerId(),
        StripeAccountId.of("acct_1"), NOW);

    when(payments.findById(PaymentId.of("pay_2"))).thenReturn(Optional.of(payment));
    when(bots.findById(bot.id())).thenReturn(Optional.of(bot));
    when(conversations.findById(convo.id())).thenReturn(Optional.of(convo));
    when(gateway.verifyAndParseWebhook(anyString(), anyString())).thenReturn(Optional.of(
        new StripeEvent("evt_2", "checkout.session.completed", "acct_1", false, Map.of(
            "id", "cs_2",
            "client_reference_id", "pay_2",
            "amount_total", 500L,
            "currency", "eur"))));

    service.handle("{}", "sig");

    ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("pnid_1"), any(), sent.capture());
    assertThat(sent.getValue()).contains("Pago recibido");
    // The ack doubles as a receipt: it confirms the exact total the customer was charged.
    assertThat(sent.getValue()).contains("Total: 5.00 €");
  }

  @Test
  void completedCheckoutEmailsTheOwnerWhenGmailIsConnected() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    bot.setNotificationEmail(Email.of("pedidos@example.org"), NOW);
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    Payment payment = Payment.startForCheckoutSession(
        PaymentId.of("pay_3"), bot.id(), convo.id(), bot.ownerId(),
        StripeAccountId.of("acct_1"), NOW);
    Integration gmail = Integration.placeholder(
        IntegrationId.of("int_1"), bot.id(), IntegrationType.GMAIL);
    gmail.connect(OAuthTokens.of("acc-ok", "ref-ok", NOW.plusSeconds(3600)));

    when(payments.findById(PaymentId.of("pay_3"))).thenReturn(Optional.of(payment));
    when(bots.findById(bot.id())).thenReturn(Optional.of(bot));
    when(conversations.findById(convo.id())).thenReturn(Optional.of(convo));
    when(integrations.findByBotId(bot.id())).thenReturn(List.of(gmail));
    when(gateway.verifyAndParseWebhook(anyString(), anyString())).thenReturn(Optional.of(
        new StripeEvent("evt_3", "checkout.session.completed", "acct_1", false, Map.of(
            "id", "cs_3",
            "client_reference_id", "pay_3",
            "amount_total", 1200L,
            "currency", "eur"))));

    service.handle("{}", "sig");

    ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
    verify(mail).sendEmail(
        eq("acc-ok"), eq(Email.of("pedidos@example.org")),
        eq("Nuevo pedido pagado por WhatsApp"), body.capture());
    assertThat(body.getValue()).contains("Total pagado: 12.00 €");
    assertThat(body.getValue()).contains("34999111@s.whatsapp.net");
  }

  @Test
  void completedCheckoutSkipsEmailWhenGmailNotConnected() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    bot.setNotificationEmail(Email.of("pedidos@example.org"), NOW);
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    Payment payment = Payment.startForCheckoutSession(
        PaymentId.of("pay_4"), bot.id(), convo.id(), bot.ownerId(),
        StripeAccountId.of("acct_1"), NOW);

    when(payments.findById(PaymentId.of("pay_4"))).thenReturn(Optional.of(payment));
    when(bots.findById(bot.id())).thenReturn(Optional.of(bot));
    when(conversations.findById(convo.id())).thenReturn(Optional.of(convo));
    when(integrations.findByBotId(bot.id())).thenReturn(List.of()); // no Gmail integration
    when(gateway.verifyAndParseWebhook(anyString(), anyString())).thenReturn(Optional.of(
        new StripeEvent("evt_4", "checkout.session.completed", "acct_1", false, Map.of(
            "id", "cs_4",
            "client_reference_id", "pay_4",
            "amount_total", 1200L,
            "currency", "eur"))));

    service.handle("{}", "sig");

    // The WhatsApp ack still goes out, but no email is attempted without a connected grant.
    verify(whatsapp).sendText(eq("pnid_1"), any(), any());
    verifyNoInteractions(mail);
  }

  @Test
  void completedCheckoutDecrementsMetaInventoryAndClampsAtZero() {
    Bot bot = Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Shop", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    Conversation convo = Conversation.start(
        ConversationId.of("c_1"), bot.id(), WhatsappJid.of("34999111@s.whatsapp.net"), NOW);
    Payment payment = Payment.startForCheckoutSession(
        PaymentId.of("pay_1"), bot.id(), convo.id(), bot.ownerId(),
        StripeAccountId.of("acct_1"), NOW);

    when(payments.findById(PaymentId.of("pay_1"))).thenReturn(Optional.of(payment));
    when(bots.findById(bot.id())).thenReturn(Optional.of(bot));
    when(conversations.findById(convo.id())).thenReturn(Optional.of(convo));
    when(paymentItems.findByPaymentId(PaymentId.of("pay_1"))).thenReturn(List.of(
        new PaymentItemRepository.PaymentItem("sku-a", 2, 900L, "EUR", "A"),
        new PaymentItemRepository.PaymentItem("sku-b", 5, 900L, "EUR", "B"),
        new PaymentItemRepository.PaymentItem("sku-c", 1, 900L, "EUR", "C")));
    BotAsset catalogAsset = BotAsset.createCatalog(
        BotAssetId.of("ba_1"), bot.id(), bot.ownerId(), "Menú",
        new CatalogAssetData(MetaCatalogId.of("cat-1"), "biz", CatalogOrigin.CREATED, null), NOW);
    when(assets.findCatalogByBotId(bot.id())).thenReturn(Optional.of(catalogAsset));
    when(meta.listProducts("cat-1")).thenReturn(List.of(
        new CatalogProduct("m-a", "sku-a", "A", null, "EUR", 900L, null, true, 5, null),
        new CatalogProduct("m-b", "sku-b", "B", null, "EUR", 900L, null, true, 3, null),
        new CatalogProduct("m-c", "sku-c", "C", null, "EUR", 900L, null, true, null, null)));
    when(gateway.verifyAndParseWebhook(anyString(), anyString())).thenReturn(Optional.of(
        new StripeEvent("evt_1", "checkout.session.completed", "acct_1", false, Map.of(
            "id", "cs_1",
            "client_reference_id", "pay_1",
            "amount_total", 3600L,
            "currency", "eur"))));

    service.handle("{}", "sig");

    verify(meta).setInventory("m-a", 3, true);
    verify(meta).setInventory("m-b", 0, false);
    verify(meta, never()).setInventory(eq("m-c"), anyInt(), anyBoolean());
    assertThat(invalidatedCatalogs).contains(bot.id());
  }
}
