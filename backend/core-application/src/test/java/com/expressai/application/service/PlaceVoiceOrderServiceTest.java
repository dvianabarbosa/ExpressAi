package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.CreateOrderCheckoutUseCase;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.Command;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.Fulfilment;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.Line;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.Mode;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase.VoiceOrderPlaced;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.PaymentItemRepository;
import com.expressai.application.port.out.PaymentItemRepository.PaymentItem;
import com.expressai.application.port.out.VoiceOrderRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.VoiceOrder;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.PaymentId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.VoiceOrderId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.lang.reflect.RecordComponent;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class PlaceVoiceOrderServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-06T12:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final ConversationId CONVERSATION_ID = ConversationId.of("conv-1");
  private static final PaymentId PAYMENT_ID = PaymentId.of("pay-1");
  private static final String CLIENT_ORDER_ID = "order-attempt-1";

  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private CreateOrderCheckoutUseCase createCheckout;
  @Mock private PaymentItemRepository paymentItems;
  @Mock private VoiceOrderRepository voiceOrders;
  @Mock private WhatsappGateway whatsapp;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private PlaceVoiceOrderService service() {
    // Real object, not a mock: ConversationMessenger is a concrete class whose only logic (the
    // canSend/channel branch) is exactly what F3's test needs to exercise for real, mirroring how
    // DecideDailyBatchServiceTest and friends already wire it in this codebase. Built lazily
    // (not a field initializer) since @Mock fields aren't populated until after construction.
    ConversationMessenger messenger = new ConversationMessenger(
            whatsapp, mock(InstagramGateway.class));
    return new PlaceVoiceOrderService(
        conversations, bots, createCheckout, paymentItems, voiceOrders, messenger, ids, clock);
  }

  /** The realistic state at the moment {@code /checkout} is called: the customer is on the phone
   *  with us right now, which is what opens the 24h customer service window (Meta: the window
   *  "starts or refreshes ... when a WhatsApp user calls you"). {@code BuildVoiceSessionContextService}
   *  stamps this when the call begins — see {@code an_inbound_call_opens_the_service_window...}
   *  there. Without the stamp the send is outside the window and the order is refused, which is
   *  exactly the case {@link #an_order_outside_the_service_window_is_refused_before_stripe} covers. */
  private static Conversation existingConversation() {
    Conversation conversation = Conversation.start(
        CONVERSATION_ID, BOT_ID, WhatsappJid.of("34999111111@s.whatsapp.net"),
        Instant.parse("2026-08-01T00:00:00Z"));
    conversation.recordInboundCall(NOW);
    return conversation;
  }

  /** Same thread, but the last contact was a call a week ago — nothing has opened the window. */
  private static Conversation conversationOutsideTheServiceWindow() {
    Conversation conversation = Conversation.start(
        CONVERSATION_ID, BOT_ID, WhatsappJid.of("34999111111@s.whatsapp.net"),
        Instant.parse("2026-08-01T00:00:00Z"));
    conversation.recordInboundCall(NOW.minus(Duration.ofDays(7)));
    return conversation;
  }

  private static Bot connectedBot() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-1"), "Bot", "personality", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "34600000091", NOW);
    return bot;
  }

  /** No WhatsApp phone number attached — {@link ConversationMessenger#canSend} is false for it,
   *  the real condition F3 guards against (not a stubbed collaborator). */
  private static Bot botWithNoWhatsappBinding() {
    return Bot.create(BOT_ID, UserId.of("u-1"), "Bot", "personality", NOW);
  }

  private static Command deliveryCommand() {
    return new Command(
        "conv-1", List.of(new Line("item-1", 2)),
        new Fulfilment(Mode.DELIVERY, "Ronda Magdalena 70"), null, CLIENT_ORDER_ID);
  }

  private static Command pickupCommand() {
    return new Command(
        "conv-1", List.of(new Line("item-1", 1)),
        new Fulfilment(Mode.PICKUP, null), null, CLIENT_ORDER_ID);
  }

  private static VoiceOrder completedOrder() {
    VoiceOrder order = VoiceOrder.reserve(
        VoiceOrderId.of("vo-1"), CLIENT_ORDER_ID, CONVERSATION_ID, NOW);
    order.complete("pay-1", 2, 2400L, "EUR", true, NOW);
    return order;
  }

  /** Stubs the collaborators every happy-path test needs, lazily via lenient() since the
   *  refusal/rejection tests never reach some of them. */
  private void stubHappyPathCollaborators() {
    lenient().when(clock.now()).thenReturn(NOW);
    lenient().when(conversations.findById(CONVERSATION_ID))
        .thenReturn(Optional.of(existingConversation()));
    lenient().when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    lenient().when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID)).thenReturn(Optional.empty());
    lenient().when(voiceOrders.insert(any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    lenient().when(voiceOrders.update(any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
    lenient().when(createCheckout.createDetailed(any())).thenReturn(Optional.of(
        new CreateOrderCheckoutUseCase.Checkout(
            "https://checkout.stripe.com/c/pay/test", PAYMENT_ID)));
    lenient().when(paymentItems.findByPaymentId(PAYMENT_ID)).thenReturn(List.of(
        new PaymentItem("item-1", 2, 1200L, "EUR", "Pad Thai")));
    lenient().when(ids.newId()).thenReturn("vo-1", "msg-1", "msg-2", "msg-3");
    lenient().when(whatsapp.sendText(any(), any(), any())).thenReturn("wamid-1");
    // Stubbed explicitly rather than left to Mockito's Optional.empty() default: "no earlier
    // identical order" is a precondition of every happy-path test here, and a default that
    // silently changed would make those tests pass for the wrong reason.
    lenient().when(voiceOrders.findRecentDuplicate(any(), any(), any()))
        .thenReturn(Optional.empty());
  }

  @Test
  void placing_an_order_creates_a_checkout_and_sends_the_link_to_whatsapp() {
    stubHappyPathCollaborators();

    VoiceOrderPlaced placed = service().place(deliveryCommand());

    assertThat(placed.itemCount()).isEqualTo(2);
    assertThat(placed.sentToWhatsapp()).isTrue();
    assertThat(placed.paymentId()).isNotBlank();

    // the customer receives the link, and the address so they can check it on screen
    ArgumentCaptor<String> textCaptor = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(any(), any(), textCaptor.capture());
    String sent = textCaptor.getValue();
    assertThat(sent).contains("https://checkout.stripe.com/c/pay/test");
    assertThat(sent).contains("Ronda Magdalena 70");
  }

  @Test
  void the_result_never_carries_the_payment_url() throws ReflectiveOperationException {
    stubHappyPathCollaborators();

    VoiceOrderPlaced placed = service().place(pickupCommand());

    // reflectively assert no component of the result contains a URL — a future field must not
    // reintroduce it, and this is the one property the whole design rests on
    for (RecordComponent c : VoiceOrderPlaced.class.getRecordComponents()) {
      Object value = c.getAccessor().invoke(placed);
      assertThat(String.valueOf(value)).doesNotContain("http");
    }
  }

  @Test
  void a_bot_on_vacation_is_refused_before_stripe_is_touched() {
    when(clock.now()).thenReturn(NOW);
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID)).thenReturn(Optional.empty());
    when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(existingConversation()));
    Bot onVacation = connectedBot();
    onVacation.configureVacationMode(
        true, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), "UTC", "closed", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(onVacation));

    assertThatThrownBy(() -> service().place(pickupCommand()))
        .isInstanceOf(IllegalStateException.class);

    verify(createCheckout, never()).createDetailed(any());
    verify(voiceOrders, never()).insert(any());
  }

  @Test
  void a_bot_that_cannot_message_the_conversation_is_refused_before_stripe_is_touched() {
    // F3: the payment URL never returns to the agent, so if the bot can't message this
    // conversation the customer has no other way to ever see it — refuse rather than mint a
    // checkout nobody can pay. Uses a bot with no WhatsApp binding at all, so
    // ConversationMessenger#canSend is false for a real reason, not a stubbed one.
    when(clock.now()).thenReturn(NOW);
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID)).thenReturn(Optional.empty());
    when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(existingConversation()));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithNoWhatsappBinding()));

    assertThatThrownBy(() -> service().place(pickupCommand()))
        .isInstanceOf(IllegalStateException.class);

    verify(createCheckout, never()).createDetailed(any());
    verify(voiceOrders, never()).insert(any());
  }

  @Test
  void a_refused_checkout_sends_nothing_and_reports_failure() {
    when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(existingConversation()));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(clock.now()).thenReturn(NOW);
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID)).thenReturn(Optional.empty());
    when(voiceOrders.insert(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(ids.newId()).thenReturn("vo-1");
    when(createCheckout.createDetailed(any())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service().place(pickupCommand()))
        .isInstanceOf(IllegalStateException.class);

    verify(whatsapp, never()).sendText(any(), any(), any());
    // Nothing external happened (createDetailed refused before minting anything) — the claim
    // must not be left dangling, or a legitimate retry with the same clientOrderId would be
    // permanently refused by a poisoned reservation.
    verify(voiceOrders).delete(CLIENT_ORDER_ID);
  }

  @Test
  void a_whatsapp_send_failure_still_reports_the_order_and_does_not_lose_the_payment() {
    stubHappyPathCollaborators();
    when(whatsapp.sendText(any(), any(), any())).thenThrow(new RuntimeException("waba down"));

    VoiceOrderPlaced placed = service().place(pickupCommand());

    assertThat(placed.sentToWhatsapp()).isFalse();
    assertThat(placed.paymentId()).isNotBlank();   // the Payment row exists; nothing is lost
    // The order still succeeded — only the message failed — so the claim must be kept, not
    // released, otherwise a retry would mint a second Stripe checkout for an order that already
    // has a real Payment row.
    verify(voiceOrders, never()).delete(any());
  }

  @Test
  void a_failure_appending_the_owner_summary_after_checkout_succeeds_does_not_release_the_claim() {
    // F1 (critical, second pass): once createDetailed has succeeded, a real Stripe checkout and a
    // real Payment exist. A transient failure in the best-effort owner-summary write (simulated
    // here via conversations.save, exactly as flagged) must neither fail this call nor release the
    // clientOrderId claim — releasing it would let a retry re-run the checkout and mint a SECOND
    // one, on a system with no refund capability. This is the interleaving the earlier suite
    // didn't cover: the WhatsApp-failure test above only exercises a failure sendLink already
    // swallows internally.
    stubHappyPathCollaborators();
    when(conversations.save(any())).thenThrow(new RuntimeException("db blip"));

    VoiceOrderPlaced placed = service().place(deliveryCommand());

    assertThat(placed.paymentId()).isNotBlank();
    verify(voiceOrders, never()).delete(any());
    ArgumentCaptor<VoiceOrder> updateCaptor = ArgumentCaptor.forClass(VoiceOrder.class);
    verify(voiceOrders).update(updateCaptor.capture());
    assertThat(updateCaptor.getValue().isComplete()).isTrue();

    // A subsequent retry with the same clientOrderId must replay the stored result, not re-run
    // the checkout a second time.
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID))
        .thenReturn(Optional.of(updateCaptor.getValue()));
    service().place(deliveryCommand());
    verify(createCheckout, times(1)).createDetailed(any());
  }

  @Test
  void a_delivery_without_an_address_is_rejected() {
    assertThatThrownBy(() -> service().place(new Command(
        "conv-1", List.of(new Line("item-1", 1)),
        new Fulfilment(Mode.DELIVERY, "  "), null, CLIENT_ORDER_ID)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void the_order_appears_in_the_conversation_thread_for_the_owner() {
    stubHappyPathCollaborators();

    service().place(deliveryCommand());

    ArgumentCaptor<Conversation> convCaptor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(convCaptor.capture());
    List<Message> messages = convCaptor.getValue().messages();
    Message last = messages.get(messages.size() - 1);
    assertThat(last.content()).contains("Ronda Magdalena 70");
    assertThat(last.content()).contains("2");
  }

  @Test
  void a_delivery_orders_total_includes_the_bots_configured_delivery_fee() {
    // F2: CreateOrderCheckoutService offers the delivery fee as a Stripe shipping option, not a
    // PaymentItem, so it never appears in the PaymentItemRepository snapshot — the spoken total
    // and the WhatsApp text must add it back in for a DELIVERY order, or both understate the
    // real charge.
    stubHappyPathCollaborators();
    Bot botWithFee = connectedBot();
    botWithFee.configureBatchPrepay(false, null, 200L, NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithFee));

    VoiceOrderPlaced placed = service().place(deliveryCommand());

    // 2 x 1200 (items) + 200 (delivery fee) = 2600
    assertThat(placed.totalMinor()).isEqualTo(2600L);
    ArgumentCaptor<String> textCaptor = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(any(), any(), textCaptor.capture());
    assertThat(textCaptor.getValue()).contains("26.00 €");
  }

  @Test
  void a_sequential_retry_with_the_same_client_order_id_replays_the_stored_result() {
    // F1: the common retry shape — the original attempt already finished by the time the retry
    // arrives. Must be a pure replay: no repository write, no Stripe call, no WhatsApp send.
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID)).thenReturn(Optional.of(completedOrder()));

    VoiceOrderPlaced placed = service().place(deliveryCommand());

    assertThat(placed).isEqualTo(new VoiceOrderPlaced("pay-1", 2, 2400L, "EUR", true));
    verify(createCheckout, never()).createDetailed(any());
    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(voiceOrders, never()).insert(any());
  }

  @Test
  void a_concurrent_retry_that_loses_the_reservation_race_returns_the_winners_result() {
    // F1: two simultaneous retries must not both insert. Simulated the same way
    // RecordVoiceCallServiceTest simulates its own race: the pre-check finds nothing (this call
    // believes it's first), the insert then loses the race on the unique constraint, and the
    // re-read finds the winner already complete.
    when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(existingConversation()));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("vo-2");
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(completedOrder()));
    when(voiceOrders.insert(any())).thenThrow(new DataIntegrityViolationException(
        "duplicate key value violates unique constraint \"voice_orders_client_order_id_key\""));

    VoiceOrderPlaced placed = service().place(deliveryCommand());

    assertThat(placed).isEqualTo(new VoiceOrderPlaced("pay-1", 2, 2400L, "EUR", true));
    verify(createCheckout, never()).createDetailed(any());
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void a_concurrent_retry_that_finds_an_in_flight_reservation_is_refused_rather_than_racing_it() {
    // F1: the winner hasn't finished yet (still mid-checkout) when the loser re-reads — the loser
    // must refuse rather than proceed to its own checkout, matching "every ambiguous state
    // resolves to not paid, not confirmed".
    VoiceOrder inFlight = VoiceOrder.reserve(
        VoiceOrderId.of("vo-3"), CLIENT_ORDER_ID, CONVERSATION_ID, NOW);
    when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(existingConversation()));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("vo-4");
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(inFlight));
    when(voiceOrders.insert(any())).thenThrow(new DataIntegrityViolationException(
        "duplicate key value violates unique constraint \"voice_orders_client_order_id_key\""));

    assertThatThrownBy(() -> service().place(deliveryCommand()))
        .isInstanceOf(IllegalStateException.class);

    verify(createCheckout, never()).createDetailed(any());
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void a_fresh_in_flight_reservation_found_via_the_fast_path_is_refused_not_reclaimed() {
    // Staleness, the "still fresh" side: an in-flight reservation well inside
    // STALE_RESERVATION_WINDOW must be refused, exactly like the concurrent-race case above, and
    // must NOT be reclaimed (no delete, no second checkout).
    VoiceOrder freshInFlight = VoiceOrder.reserve(
        VoiceOrderId.of("vo-6"), CLIENT_ORDER_ID, CONVERSATION_ID, NOW.minusSeconds(5));
    when(clock.now()).thenReturn(NOW);
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID)).thenReturn(Optional.of(freshInFlight));

    assertThatThrownBy(() -> service().place(deliveryCommand()))
        .isInstanceOf(IllegalStateException.class);

    verify(voiceOrders, never()).delete(any());
    verify(createCheckout, never()).createDetailed(any());
  }

  @Test
  void a_stale_in_flight_reservation_is_reclaimed_rather_than_refused_forever() {
    // Staleness, the "abandoned" side: the owning attempt for an earlier call crashed after
    // claiming clientOrderId but before completing or releasing it. Once
    // STALE_RESERVATION_WINDOW has passed, this must be reclaimable — a transient crash must not
    // turn into a permanently dead clientOrderId.
    stubHappyPathCollaborators();
    VoiceOrder abandoned = VoiceOrder.reserve(
        VoiceOrderId.of("vo-5"), CLIENT_ORDER_ID, CONVERSATION_ID,
        NOW.minus(PlaceVoiceOrderService.STALE_RESERVATION_WINDOW).minusSeconds(1));
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID)).thenReturn(Optional.of(abandoned));

    VoiceOrderPlaced placed = service().place(deliveryCommand());

    verify(voiceOrders).delete(CLIENT_ORDER_ID);
    verify(createCheckout).createDetailed(any());
    assertThat(placed.sentToWhatsapp()).isTrue();
  }

  @Test
  void a_timed_out_request_retried_under_the_same_key_yields_one_checkout_and_one_whatsapp_send() {
    // C2 end to end, from the server's side: context.place_order now retries inside a single
    // invocation under the one clientOrderId it was given (the timeout may well have landed on a
    // request that already succeeded). Both POSTs therefore reach here with the same key, and the
    // second must replay — one Stripe checkout, one payment link, on a system with no refunds.
    stubHappyPathCollaborators();
    // A real ledger rather than a canned Optional: the second call must see what the first wrote.
    List<VoiceOrder> ledger = new java.util.ArrayList<>();
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID))
        .thenAnswer(invocation -> ledger.stream().findFirst());
    when(voiceOrders.insert(any())).thenAnswer(invocation -> {
      VoiceOrder order = invocation.getArgument(0);
      ledger.add(order);
      return order;
    });

    VoiceOrderPlaced first = service().place(deliveryCommand());
    VoiceOrderPlaced retried = service().place(deliveryCommand());

    assertThat(retried).isEqualTo(first);
    verify(createCheckout, times(1)).createDetailed(any());
    verify(whatsapp, times(1)).sendText(any(), any(), any());
  }

  // --- C3: the 24h customer service window ------------------------------------------------------

  @Test
  void an_order_outside_the_service_window_is_refused_before_stripe() {
    // Every other business-initiated send in this codebase checks the window
    // (SendDailyRemindersService, SendAppointmentRemindersService, SendReferralKitService,
    // SendApiMessageService); this one minted a Stripe checkout first and found out afterwards.
    // A conversation whose last contact was a week ago is outside it, so the free-form link send
    // would be rejected by Meta — and there is no refund path for the checkout already minted.
    when(clock.now()).thenReturn(NOW);
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID)).thenReturn(Optional.empty());
    when(conversations.findById(CONVERSATION_ID))
        .thenReturn(Optional.of(conversationOutsideTheServiceWindow()));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));

    assertThatThrownBy(() -> service().place(pickupCommand()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("window");

    verify(createCheckout, never()).createDetailed(any());
    verify(voiceOrders, never()).insert(any());
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void the_live_call_itself_opens_the_window_so_a_first_time_phone_caller_can_order() {
    // The flip side, and the reason the check above is safe to add at all: a caller who has never
    // sent this bot a WhatsApp message has no inbound message — but an inbound WhatsApp CALL opens
    // the same window ("regardless of if you accept the call or not"), and
    // BuildVoiceSessionContextService stamps it when the call begins.
    stubHappyPathCollaborators();
    Conversation firstTimeCaller = Conversation.start(
        CONVERSATION_ID, BOT_ID, WhatsappJid.of("34999111111@s.whatsapp.net"),
        Instant.parse("2026-08-01T00:00:00Z"));
    assertThat(firstTimeCaller.withinServiceWindow(NOW)).isFalse();  // no message, ever
    firstTimeCaller.recordInboundCall(NOW);
    when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(firstTimeCaller));

    VoiceOrderPlaced placed = service().place(pickupCommand());

    assertThat(placed.sentToWhatsapp()).isTrue();
  }

  // --- C2: the second duplicate shape (a re-placed order under a NEW key) -----------------------

  @Test
  void an_identical_order_replayed_under_a_new_key_returns_the_first_and_mints_no_second_checkout() {
    // The agent polls for payment for 120s, gives up, tells the caller it didn't go through, and
    // re-places the same order. clientOrderId cannot catch that — the key is brand new — so
    // without the content fingerprint this is a second Stripe checkout and a second payment link
    // for one order, unrecoverable on a system with no refunds.
    stubHappyPathCollaborators();
    when(voiceOrders.findByClientOrderId("a-brand-new-key")).thenReturn(Optional.empty());
    when(voiceOrders.findRecentDuplicate(any(), any(), any()))
        .thenReturn(Optional.of(completedOrder()));

    Command sameOrderNewKey = new Command(
        "conv-1", List.of(new Line("item-1", 2)),
        new Fulfilment(Mode.DELIVERY, "Ronda Magdalena 70"), null, "a-brand-new-key");
    VoiceOrderPlaced placed = service().place(sameOrderNewKey);

    assertThat(placed).isEqualTo(new VoiceOrderPlaced("pay-1", 2, 2400L, "EUR", true));
    verify(createCheckout, never()).createDetailed(any());
    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(voiceOrders, never()).insert(any());
  }

  @Test
  void the_replay_guard_looks_up_this_conversations_own_fingerprint_within_a_bounded_window() {
    // Proves the lookup is actually scoped: same conversation, the order's own fingerprint, and a
    // cutoff exactly DUPLICATE_ORDER_WINDOW back — not a blanket "any recent order".
    stubHappyPathCollaborators();

    service().place(deliveryCommand());

    ArgumentCaptor<String> fingerprint = ArgumentCaptor.forClass(String.class);
    ArgumentCaptor<Instant> notBefore = ArgumentCaptor.forClass(Instant.class);
    verify(voiceOrders).findRecentDuplicate(
        eq(CONVERSATION_ID), fingerprint.capture(), notBefore.capture());
    assertThat(fingerprint.getValue())
        .isEqualTo(PlaceVoiceOrderService.fingerprintOf(deliveryCommand()));
    assertThat(notBefore.getValue())
        .isEqualTo(NOW.minus(PlaceVoiceOrderService.DUPLICATE_ORDER_WINDOW));
  }

  @Test
  void a_different_order_on_the_same_conversation_is_not_suppressed() {
    // The guard must not block a genuinely different second order later in the same call ("y un
    // refresco tambien") — the fingerprints differ, so the lookup misses and the checkout runs.
    assertThat(PlaceVoiceOrderService.fingerprintOf(deliveryCommand()))
        .isNotEqualTo(PlaceVoiceOrderService.fingerprintOf(pickupCommand()));

    stubHappyPathCollaborators();
    when(voiceOrders.findByClientOrderId("second-order")).thenReturn(Optional.empty());

    VoiceOrderPlaced placed = service().place(new Command(
        "conv-1", List.of(new Line("item-2", 1)),
        new Fulfilment(Mode.PICKUP, null), null, "second-order"));

    assertThat(placed.paymentId()).isNotBlank();
    verify(createCheckout).createDetailed(any());
  }

  @Test
  void the_fingerprint_ignores_line_ordering_but_not_the_note_or_the_address() {
    Command a = new Command("conv-1",
        List.of(new Line("s-1", 1), new Line("s-2", 2)),
        new Fulfilment(Mode.DELIVERY, "Ronda Magdalena 70"), "sin cebolla", "k1");
    Command reordered = new Command("conv-1",
        List.of(new Line("s-2", 2), new Line("s-1", 1)),
        new Fulfilment(Mode.DELIVERY, "Ronda Magdalena 70"), "sin cebolla", "k2");
    Command otherNote = new Command("conv-1",
        List.of(new Line("s-1", 1), new Line("s-2", 2)),
        new Fulfilment(Mode.DELIVERY, "Ronda Magdalena 70"), "con extra de queso", "k3");
    Command otherAddress = new Command("conv-1",
        List.of(new Line("s-1", 1), new Line("s-2", 2)),
        new Fulfilment(Mode.DELIVERY, "Calle Mayor 1"), "sin cebolla", "k4");

    assertThat(PlaceVoiceOrderService.fingerprintOf(a))
        .isEqualTo(PlaceVoiceOrderService.fingerprintOf(reordered));
    assertThat(PlaceVoiceOrderService.fingerprintOf(a))
        .isNotEqualTo(PlaceVoiceOrderService.fingerprintOf(otherNote));
    assertThat(PlaceVoiceOrderService.fingerprintOf(a))
        .isNotEqualTo(PlaceVoiceOrderService.fingerprintOf(otherAddress));
    // Hashed, so a delivery address never lands in a second stored column.
    assertThat(PlaceVoiceOrderService.fingerprintOf(a)).doesNotContain("Ronda");
  }

  // --- I3: the documented guarantee that a key cannot be replayed onto another conversation ----

  @Test
  void a_replay_of_a_known_key_carrying_a_different_conversation_is_rejected() {
    // context.place_order's docstring has promised this since it was written ("a retry carrying a
    // different conversation_id under a known key is rejected"); the fast path replayed the stored
    // result without ever comparing, which would hand this caller another caller's paymentId and
    // totals to poll and confirm as paid. Same rule, same reason as
    // RecordVoiceCallService#requireSameConversation.
    VoiceOrder someoneElses = VoiceOrder.reserve(
        VoiceOrderId.of("vo-9"), CLIENT_ORDER_ID, ConversationId.of("conv-other"), NOW);
    someoneElses.complete("pay-other", 3, 9900L, "EUR", true, NOW);
    when(voiceOrders.findByClientOrderId(CLIENT_ORDER_ID))
        .thenReturn(Optional.of(someoneElses));

    assertThatThrownBy(() -> service().place(deliveryCommand()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("conv-other");

    verify(createCheckout, never()).createDetailed(any());
  }

  // --- I1: the fulfilment mode reaches the checkout ---------------------------------------------

  @Test
  void the_checkout_is_pinned_to_the_fulfilment_mode_agreed_on_the_call() {
    // Without this, the delivery fee stays a customer-selectable Stripe shipping option with the
    // free pickup entry preselected: a DELIVERY order quoted with the fee can be paid without it.
    stubHappyPathCollaborators();

    service().place(deliveryCommand());

    ArgumentCaptor<CreateOrderCheckoutUseCase.Command> captor =
        ArgumentCaptor.forClass(CreateOrderCheckoutUseCase.Command.class);
    verify(createCheckout).createDetailed(captor.capture());
    assertThat(captor.getValue().fulfilment())
        .isEqualTo(CreateOrderCheckoutUseCase.Fulfilment.DELIVERY);
  }

  @Test
  void a_pickup_order_is_pinned_to_pickup() {
    stubHappyPathCollaborators();

    service().place(pickupCommand());

    ArgumentCaptor<CreateOrderCheckoutUseCase.Command> captor =
        ArgumentCaptor.forClass(CreateOrderCheckoutUseCase.Command.class);
    verify(createCheckout).createDetailed(captor.capture());
    assertThat(captor.getValue().fulfilment())
        .isEqualTo(CreateOrderCheckoutUseCase.Fulfilment.PICKUP);
  }

  // --- I2: the note is read by something ---------------------------------------------------------

  @Test
  void the_note_reaches_the_customers_message_and_the_owners_thread() {
    // "sin cebolla" was accepted, validated, carried through the DTO and the Command, and then
    // read by nothing — the agent confirmed it aloud and the kitchen never saw it.
    stubHappyPathCollaborators();

    service().place(new Command(
        "conv-1", List.of(new Line("item-1", 2)),
        new Fulfilment(Mode.DELIVERY, "Ronda Magdalena 70"), "sin cebolla", CLIENT_ORDER_ID));

    ArgumentCaptor<String> textCaptor = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(any(), any(), textCaptor.capture());
    assertThat(textCaptor.getValue()).contains("sin cebolla");

    ArgumentCaptor<Conversation> convCaptor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(convCaptor.capture());
    List<Message> messages = convCaptor.getValue().messages();
    assertThat(messages.get(messages.size() - 1).content()).contains("sin cebolla");
  }

  @Test
  void no_note_renders_no_note_line_anywhere() {
    stubHappyPathCollaborators();

    service().place(deliveryCommand());

    ArgumentCaptor<String> textCaptor = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(any(), any(), textCaptor.capture());
    assertThat(textCaptor.getValue()).doesNotContain("Nota:");
  }
}
