package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.BuildVoiceSessionContextUseCase.Command;
import com.expressai.application.port.in.BuildVoiceSessionContextUseCase.VoiceSessionContext;
import com.expressai.application.port.out.AiGateway.SellableOption;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.spend.AiCredential;
import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.AiKeyUnavailableException;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.application.spend.SpendGuard;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.VoiceCallSettings;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BuildVoiceSessionContextServiceTest {

  // Thursday 2026-08-06, 09:00 UTC = 11:00 Europe/Madrid.
  private static final Instant NOW = Instant.parse("2026-08-06T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final UserId OWNER = UserId.of("u-1");
  private static final String CALLED = "34600000091";
  private static final String CALLER = "34600000092";

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private FoodOrderingToolkit foodOrdering;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private BuildVoiceSessionContextService service() {
    return serviceFor(voiceBot());
  }

  private BuildVoiceSessionContextService serviceWithTransferAvailable() {
    return serviceFor(transferAvailableVoiceBot());
  }

  private BuildVoiceSessionContextService onVacationService() {
    Bot bot = voiceBot();
    bot.configureVacationMode(
        true, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 10),
        "Europe/Madrid", "Volvemos pronto", NOW);
    return serviceFor(bot);
  }

  /** A voice-enabled bot with an active Stripe Connect link and two catalog items, mirroring the
   *  exact gate {@code IngestIncomingWhatsappMessageService}/{@code IngestIncomingInstagramMessageService}
   *  already apply before calling {@code loadSellableOptions}: a catalog is only worth exposing
   *  to the agent when Stripe is actually connected to take the payment. */
  private BuildVoiceSessionContextService serviceWithCatalog() {
    Bot bot = voiceBot();
    BuildVoiceSessionContextService service = serviceFor(bot);
    lenient().when(foodOrdering.isStripeReady(bot)).thenReturn(true);
    lenient().when(foodOrdering.loadSellableOptions(bot)).thenReturn(List.of(
        new SellableOption("item-1", "Feijoada Leve", "Marmita de feijoada", "eur", 1150L, 5),
        new SellableOption("item-2", "Bowl de Frango", "Marmita de frango", "eur", 990L, null)));
    return service;
  }

  /** Same fixture as {@link #serviceWithCatalog()} but on a closure: {@code isStripeReady} is
   *  stubbed {@code true} deliberately — unlike {@link #serviceWithCatalog()}'s stub, an
   *  unstubbed mock returns {@code false} for a boolean by default, which would empty the catalog
   *  via the Stripe branch regardless of vacation and make the vacation test pass for the wrong
   *  reason. Stubbing it true here means the empty catalog this fixture proves can only come from
   *  {@code onVacation}. */
  private BuildVoiceSessionContextService onVacationServiceWithCatalog() {
    Bot bot = voiceBot();
    bot.configureVacationMode(
        true, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 10),
        "Europe/Madrid", "Volvemos pronto", NOW);
    BuildVoiceSessionContextService service = serviceFor(bot);
    lenient().when(foodOrdering.isStripeReady(bot)).thenReturn(true);
    lenient().when(foodOrdering.loadSellableOptions(bot)).thenReturn(List.of(
        new SellableOption("item-1", "Feijoada Leve", "Marmita de feijoada", "eur", 1150L, 5)));
    return service;
  }

  /** Stubs are lenient because not every test reaches every collaborator (e.g. the
   *  capability-refusal and blank-caller tests short-circuit before the conversation lookup). */
  private BuildVoiceSessionContextService serviceFor(Bot bot) {
    lenient().when(clock.now()).thenReturn(NOW);
    lenient().when(bots.findByWhatsappNumber(CALLED)).thenReturn(Optional.of(bot));
    lenient().when(conversations.findByBotIdAndJid(eq(BOT_ID), any()))
        .thenReturn(Optional.of(existingConversation()));
    return new BuildVoiceSessionContextService(bots, conversations, foodOrdering, ids, clock);
  }

  /** A voice-enabled bot with an explicit business zone (Europe/Madrid, via the daily-reminder
   *  timezone slot — any of the zone-bearing features would do). {@code transferDays} deliberately
   *  excludes Thursday so the base fixture exercises "outside the window", not "no zone". */
  private static Bot voiceBot() {
    Bot bot = Bot.create(
        BOT_ID, OWNER, "Casa Ejemplo",
        "Somos **Casa Ejemplo**, cocina casera de la zona. Hacemos marmitas para llevar.", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", CALLED, NOW);
    bot.configureDailyReminder(true, "Europe/Madrid", null, NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(
        new VoiceCallSettings(
            true, "Ana", "34600000000",
            Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
            LocalTime.of(9, 0), LocalTime.of(18, 0)),
        NOW);
    return bot;
  }

  /** Same shape as {@link #voiceBot()} but with no operating-hours/order-cutoff/daily-reminder
   *  zone configured anywhere, and a transfer window that WOULD be open right now if evaluated
   *  against Europe/Madrid (Thursday, 09:00–18:00) — proving the fail-safe actually bites rather
   *  than passing for the unrelated reason "outside the window". */
  private static Bot zonelessVoiceBot() {
    Bot bot = Bot.create(
        BOT_ID, OWNER, "Casa Ejemplo",
        "Somos Casa Ejemplo, cocina casera de la zona.", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", CALLED, NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(
        new VoiceCallSettings(
            true, "Ana", "34600000000",
            Set.of(DayOfWeek.THURSDAY),
            LocalTime.of(9, 0), LocalTime.of(18, 0)),
        NOW);
    return bot;
  }

  /** Same shape as {@link #voiceBot()} but with a resolvable zone AND a transfer window that
   *  covers NOW (Thursday, 09:00-18:00 Europe/Madrid) — the "owner configured a transfer number
   *  and is reachable right now" scenario the true branch of transferAvailable exists for. */
  private static Bot transferAvailableVoiceBot() {
    Bot bot = Bot.create(
        BOT_ID, OWNER, "Casa Ejemplo",
        "Somos Casa Ejemplo, cocina casera de la zona.", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", CALLED, NOW);
    bot.configureDailyReminder(true, "Europe/Madrid", null, NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(
        new VoiceCallSettings(
            true, "Ana", "34600000095",
            Set.of(DayOfWeek.THURSDAY),
            LocalTime.of(9, 0), LocalTime.of(18, 0)),
        NOW);
    return bot;
  }

  /** Same fixture as {@link #voiceBot()} but never opted into reminders at all —
   *  {@code dailyReminderEnabled()} defaults to {@code false} until {@code configureDailyReminder}
   *  is called, which this fixture deliberately skips. */
  private static Bot voiceBotWithoutReminders() {
    Bot bot = Bot.create(
        BOT_ID, OWNER, "Casa Ejemplo",
        "Somos Casa Ejemplo, cocina casera de la zona.", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", CALLED, NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    bot.configureVoiceCalls(
        new VoiceCallSettings(
            true, "Ana", "34600000000",
            Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
            LocalTime.of(9, 0), LocalTime.of(18, 0)),
        NOW);
    return bot;
  }

  /** Same fixture as {@link #voiceBot()} but with the VOICE_CALLS capability revoked after the
   *  settings were configured — the persistence-rehydration scenario Task 1 called out, where a
   *  bot can hold {@code voiceCalls} settings without currently holding the capability. */
  private static Bot voiceBotWithRevokedCapability() {
    Bot bot = voiceBot();
    bot.setCapabilities(List.of(), NOW);
    return bot;
  }

  /** F1: the owner's dashboard toggle switched off — the capability is still provisioned, the
   *  settings row still exists, but {@code enabled} is false. This is the ordinary "I turned it
   *  off" path, not a revoked capability. */
  private static Bot voiceBotWithDisabledSettings() {
    Bot bot = voiceBot();
    bot.configureVoiceCalls(
        new VoiceCallSettings(
            false, "Ana", "34600000000",
            Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
            LocalTime.of(9, 0), LocalTime.of(18, 0)),
        NOW);
    return bot;
  }

  /** F1: capability granted, but voice-call settings were never configured at all — {@code
   *  bot.voiceCalls()} is empty. Must refuse the same as "disabled", not default to "on": a bot
   *  the owner never opted into answering calls with has no expressed consent to do so. */
  private static Bot voiceBotWithNoSettings() {
    Bot bot = Bot.create(
        BOT_ID, OWNER, "Casa Ejemplo",
        "Somos Casa Ejemplo, cocina casera de la zona.", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", CALLED, NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_VOICE_CALLS), NOW);
    return bot;
  }

  private static Conversation existingConversation() {
    return Conversation.start(
        ConversationId.of("conv-1"), BOT_ID, WhatsappJid.of(CALLER + "@s.whatsapp.net"), NOW);
  }

  private static Command command(String called, String caller) {
    return new Command(called, caller);
  }

  @Test
  void instructions_carry_the_bots_personality_and_the_voice_preamble() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("Casa Ejemplo"); // from bots.personality
    assertThat(ctx.instructions()).contains("asistente virtual"); // AI disclosure (EU AI Act Art. 50)
    assertThat(ctx.instructions()).contains("no leas"); // voice delivery preamble
  }

  @Test
  void spokenInstructionsCarryTheAddressButNoLinks() {
    Bot bot = voiceBot();
    bot.setBusinessProfile(new BusinessProfile("https://ana.example", "Meal prep", "C/ Major 12",
        "Castelló", "12001", null, "ana", null), NOW);
    VoiceSessionContext ctx = serviceFor(bot).build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("- address: C/ Major 12, 12001 Castelló");
    assertThat(ctx.instructions()).doesNotContain("https://ana.example").doesNotContain("@ana");
  }

  @Test
  void instructions_strip_nothing_from_the_personality_but_forbid_chat_formatting() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));
    assertThat(ctx.instructions()).doesNotContain("**");
  }

  @Test
  void a_bot_on_vacation_is_flagged_and_told_it_cannot_take_orders() {
    VoiceSessionContext ctx = onVacationService().build(command(CALLED, CALLER));

    assertThat(ctx.onVacation()).isTrue();
    // F5: "cerrado" alone doesn't prove the deterministic ESTADO/CERRADO append fired — the
    // pre-existing vacation time-context (buildBotTimeContext) already says "cerrado" on its own,
    // so that assertion passed even with the append deleted entirely. "no tomes pedidos" only
    // appears in the deterministic append, so this is the one string that actually guards "a
    // closed kitchen must never take an order" (verified by temporarily deleting the append: this
    // assertion fails, "cerrado" alone would not have).
    assertThat(ctx.instructions()).contains("no tomes pedidos");
  }

  @Test
  void the_caller_is_resolved_to_their_existing_conversation() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));
    assertThat(ctx.conversationId()).isEqualTo("conv-1");
  }

  @Test
  void transfer_is_unavailable_outside_the_configured_window() {
    // NOW is 09:00 UTC = 11:00 Madrid (the bot's configured zone) on a Thursday; settings allow
    // Mon-Tue only, so this is a real day-of-week refusal, not the no-zone fail-safe below.
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));
    assertThat(ctx.transferAvailable()).isFalse();
  }

  @Test
  void transfer_is_unavailable_when_the_bot_has_no_resolvable_timezone_even_inside_the_window() {
    // The window (Thursday 09:00-18:00) would be open if evaluated against Europe/Madrid, but the
    // bot has no operating-hours/order-cutoff/daily-reminder zone configured anywhere. An
    // unresolvable zone must refuse the transfer rather than silently fall back to some ambient
    // default zone, which could offer a human transfer at the wrong local hour.
    VoiceSessionContext ctx = serviceFor(zonelessVoiceBot()).build(command(CALLED, CALLER));
    assertThat(ctx.transferAvailable()).isFalse();
  }

  @Test
  void instructions_offer_to_take_a_message_instead_of_promising_a_transfer_when_unavailable() {
    // F3: transferAvailable is false far more often because no transfer number is configured (the
    // default, and the state of the live bot) than because it's out of hours — the old copy
    // claimed "fuera de horario" unconditionally, which was routinely a lie, and told the agent
    // not to offer any escalation even though it always offers request_human_handoff. The fixed
    // copy must not name a reason it can't verify, must not promise a transfer, and must point at
    // the escalation path that actually exists (take a message, owner replies on WhatsApp).
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.transferAvailable()).isFalse();
    assertThat(ctx.instructions()).doesNotContain("fuera de horario");
    assertThat(ctx.instructions()).contains("No puedes pasar la llamada a una persona");
    assertThat(ctx.instructions()).contains("WhatsApp");
  }

  @Test
  void the_agent_is_told_it_cannot_bridge_a_call_even_when_the_owner_is_reachable() {
    // No PSTN bridge exists on this line: once an owner configures a transfer number and is
    // reachable, the true branch used to inject nothing at all, leaving the agent free to
    // promise a bridged call it can never deliver. The no-bridge instruction must be
    // unconditional; transferAvailable may only change the follow-up about how soon the customer
    // hears back.
    VoiceSessionContext ctx = serviceWithTransferAvailable().build(command(CALLED, CALLER));

    assertThat(ctx.transferAvailable()).isTrue();
    // it must never offer to put the caller through: no PSTN bridge exists
    assertThat(ctx.instructions()).contains("No puedes pasar la llamada");
    // but it may say the owner is around and will come back quickly
    assertThat(ctx.instructions()).contains("ahora mismo está disponible");
  }

  @Test
  void out_of_hours_the_agent_says_the_business_will_reply_later() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.transferAvailable()).isFalse();
    assertThat(ctx.instructions()).contains("No puedes pasar la llamada");
    assertThat(ctx.instructions()).contains("contestará por WhatsApp");
  }

  @Test
  void the_call_is_refused_when_the_bot_has_no_voice_calls_capability() {
    BuildVoiceSessionContextService service = serviceFor(voiceBotWithRevokedCapability());

    assertThatThrownBy(() -> service.build(command(CALLED, CALLER)))
        .isInstanceOf(CapabilityNotProvisionedException.class);
  }

  @Test
  void the_call_is_refused_when_the_owner_has_switched_voice_calls_off() {
    // F1: enabled==false must be a real kill switch, not decorative. Same refusal shape as a
    // missing capability — the voice agent's /session failure path already turns this into "say
    // the fallback line and hang up" rather than a conversation.
    BuildVoiceSessionContextService service = serviceFor(voiceBotWithDisabledSettings());

    assertThatThrownBy(() -> service.build(command(CALLED, CALLER)))
        .isInstanceOf(CapabilityNotProvisionedException.class);
  }

  @Test
  void the_call_is_refused_when_voice_call_settings_were_never_configured() {
    // F1: absent settings must refuse too, not default to "on" — a bot the owner never opted into
    // answering calls with has no expressed consent to do so.
    BuildVoiceSessionContextService service = serviceFor(voiceBotWithNoSettings());

    assertThatThrownBy(() -> service.build(command(CALLED, CALLER)))
        .isInstanceOf(CapabilityNotProvisionedException.class);
  }

  // --- Whose OpenAI key the call runs on (spec ai-provider-keys) ---

  private static SpendGuard voiceGuard(boolean planAllowed, boolean platformAllowed) {
    return new SpendGuard() {
      @Override
      public boolean platformCapReached(String botId) {
        return false;
      }

      @Override
      public boolean voicePlanAllowed(String botId) {
        return planAllowed;
      }

      @Override
      public boolean platformVoiceAllowed(String botId) {
        return platformAllowed;
      }
    };
  }

  /** Answers {@code resolveContinuing(OPENAI)} the way {@code AiCredentialsService} would, and
   *  remembers which bot the thread was attributed to when it was asked. */
  private static final class FakeCredentials implements AiCredentials {
    private final AiCredential answer;
    private final boolean failing;
    String attributedTo;

    FakeCredentials(AiCredential answer, boolean failing) {
      this.answer = answer;
      this.failing = failing;
    }

    @Override
    public AiCredential resolve(AiProvider provider) {
      return resolveContinuing(provider);
    }

    @Override
    public AiCredential resolveContinuing(AiProvider provider) {
      assertThat(provider).isEqualTo(AiProvider.OPENAI);
      attributedTo = SpendAttribution.currentBotId().orElse(null);
      if (failing) {
        throw new AiKeyUnavailableException(provider);
      }
      return answer;
    }

    @Override
    public void markFailing(AiProvider provider, AiKeyFailureReason reason) {}
  }

  private BuildVoiceSessionContextService voiceService(SpendGuard guard, AiCredentials credentials) {
    BuildVoiceSessionContextService service = serviceFor(voiceBot());
    service.setSpendGuard(guard);
    service.setCredentials(credentials);
    return service;
  }

  @Test
  void a_free_account_that_is_not_sponsored_gets_no_call_even_with_an_openai_key() {
    FakeCredentials credentials =
        new FakeCredentials(new AiCredential("sk-owner", PaidBy.OWNER), false);
    BuildVoiceSessionContextService service = voiceService(voiceGuard(false, false), credentials);

    assertThatThrownBy(() -> service.build(command(CALLED, CALLER)))
        .isInstanceOf(SpendCapReachedException.class)
        .extracting(e -> ((SpendCapReachedException) e).provider())
        .isEqualTo(AiProvider.OPENAI);
  }

  @Test
  void a_paid_account_without_an_openai_key_gets_no_call_once_its_notice_period_is_over() {
    FakeCredentials credentials =
        new FakeCredentials(new AiCredential("sk-platform", PaidBy.PLATFORM), false);
    BuildVoiceSessionContextService service = voiceService(voiceGuard(true, false), credentials);

    assertThatThrownBy(() -> service.build(command(CALLED, CALLER)))
        .isInstanceOf(SpendCapReachedException.class);
  }

  @Test
  void a_paid_account_with_an_openai_key_gets_the_key_and_the_call_is_paid_by_the_owner() {
    FakeCredentials credentials =
        new FakeCredentials(new AiCredential("sk-owner", PaidBy.OWNER), false);
    BuildVoiceSessionContextService service = voiceService(voiceGuard(true, false), credentials);

    VoiceSessionContext ctx = service.build(command(CALLED, CALLER));

    assertThat(ctx.openaiApiKey()).isEqualTo("sk-owner");
    assertThat(ctx.paidBy()).isEqualTo(PaidBy.OWNER);
    // The key lookup is attributed to the bot being called, like every other entry point.
    assertThat(credentials.attributedTo).isEqualTo(BOT_ID.value());
    assertThat(SpendAttribution.currentBotId()).isEmpty();
    assertThat(ctx.toString()).doesNotContain("sk-owner");
  }

  @Test
  void a_failing_openai_key_refuses_the_call_instead_of_using_the_platform_key() {
    FakeCredentials credentials = new FakeCredentials(null, true);
    BuildVoiceSessionContextService service = voiceService(voiceGuard(true, true), credentials);

    assertThatThrownBy(() -> service.build(command(CALLED, CALLER)))
        .isInstanceOf(AiKeyUnavailableException.class);
  }

  @Test
  void a_sponsored_account_or_one_in_its_notice_period_runs_the_call_on_the_platform_key() {
    FakeCredentials credentials =
        new FakeCredentials(new AiCredential("sk-platform", PaidBy.PLATFORM), false);
    BuildVoiceSessionContextService service = voiceService(voiceGuard(true, true), credentials);

    VoiceSessionContext ctx = service.build(command(CALLED, CALLER));

    assertThat(ctx.openaiApiKey()).isEqualTo("sk-platform");
    assertThat(ctx.paidBy()).isEqualTo(PaidBy.PLATFORM);
  }

  @Test
  void the_call_is_refused_when_the_caller_number_is_blank() {
    // No stubbing needed: validation happens before any repository is touched.
    BuildVoiceSessionContextService service =
        new BuildVoiceSessionContextService(bots, conversations, foodOrdering, ids, clock);

    assertThatThrownBy(() -> service.build(command(CALLED, "")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void the_call_is_refused_when_the_caller_number_is_not_e164_digits() {
    BuildVoiceSessionContextService service =
        new BuildVoiceSessionContextService(bots, conversations, foodOrdering, ids, clock);

    assertThatThrownBy(() -> service.build(command(CALLED, "+34 600 000 092")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void the_catalog_carries_ids_prices_and_stock_for_a_bot_with_products() {
    VoiceSessionContext ctx = serviceWithCatalog().build(command(CALLED, CALLER));

    assertThat(ctx.catalog()).hasSize(2);
    assertThat(ctx.catalog().get(0).sellableId()).isEqualTo("item-1");
    assertThat(ctx.catalog().get(0).name()).isEqualTo("Feijoada Leve");
    assertThat(ctx.catalog().get(0).priceMinor()).isEqualTo(1150L);
    assertThat(ctx.catalog().get(0).currency()).isEqualTo("eur");
  }

  @Test
  void a_bot_without_products_gets_an_empty_catalog_not_null() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));
    assertThat(ctx.catalog()).isEmpty();
  }

  @Test
  void the_catalog_is_empty_during_a_closure_so_the_agent_cannot_offer_to_sell() {
    VoiceSessionContext ctx = onVacationServiceWithCatalog()
        .build(command(CALLED, CALLER));

    assertThat(ctx.onVacation()).isTrue();
    assertThat(ctx.catalog()).isEmpty();
  }

  // --- C1: the catalog must reach the INSTRUCTIONS, not just the response --------------------
  // The response's `catalog` is only used by agent.py to decide whether to offer the ordering
  // tool. The model itself was never shown a single id, name or price — so it could not produce a
  // valid sellableId, and no voice order could ever succeed. The chat channel has always done
  // both halves (AnthropicAiGateway lists the catalog products in the system prompt AND pins
  // retailer_id to an enum of the real ids); voice must too.

  @Test
  void the_instructions_list_every_catalog_id_so_the_model_can_order_by_id() {
    VoiceSessionContext ctx = serviceWithCatalog().build(command(CALLED, CALLER));

    assertThat(ctx.catalog()).isNotEmpty();
    for (var item : ctx.catalog()) {
      assertThat(ctx.instructions())
          .as("instructions must carry id %s", item.sellableId())
          .contains(item.sellableId());
      assertThat(ctx.instructions()).contains(item.name());
    }
  }

  @Test
  void the_instructions_carry_the_price_and_forbid_reading_ids_aloud() {
    VoiceSessionContext ctx = serviceWithCatalog().build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("11,50 €");   // 1150 minor units, spoken-shaped
    assertThat(ctx.instructions()).contains("9,90 €");
    // An id read aloud is worse than useless on a phone call.
    assertThat(ctx.instructions()).contains("NUNCA leas un identificador en voz alta");
  }

  @Test
  void a_catalog_makes_the_instructions_permit_closing_the_order_on_the_call() {
    // The voice preamble's blanket "no puedes cerrar pedidos por teléfono" flatly contradicts the
    // place_order tool the agent is holding, and the model obeys the sentence over the tool.
    VoiceSessionContext ctx = serviceWithCatalog().build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("place_order");
    assertThat(ctx.instructions()).doesNotContain("No puedes cobrar ni cerrar pedidos");
  }

  @Test
  void no_catalog_leaves_no_catalog_section_and_keeps_the_no_ordering_line() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.catalog()).isEmpty();
    assertThat(ctx.instructions()).doesNotContain("CARTA");
    assertThat(ctx.instructions()).contains("No puedes cobrar ni cerrar pedidos");
  }

  // --- C3: an inbound call opens the 24h customer service window -----------------------------

  @Test
  void an_inbound_call_opens_the_customer_service_window_on_the_conversation() {
    // Meta's Calling API pricing documentation: the customer service window "starts or refreshes
    // ... when a WhatsApp user calls you, regardless of if you accept the call or not". Recorded
    // explicitly here (and persisted, mid-call) so PlaceVoiceOrderService can check the window
    // before minting a checkout instead of assuming it — a first-time phone caller has no inbound
    // WhatsApp message at all.
    // The fixture's conversation is a plain thread with no messages — outside the window, and it
    // stays that way unless the call itself is recorded.
    assertThat(existingConversation().withinServiceWindow(NOW)).isFalse();

    service().build(command(CALLED, CALLER));

    org.mockito.ArgumentCaptor<Conversation> captor =
        org.mockito.ArgumentCaptor.forClass(Conversation.class);
    org.mockito.Mockito.verify(conversations).save(captor.capture());
    assertThat(captor.getValue().lastInboundCallAt()).contains(NOW);
    assertThat(captor.getValue().withinServiceWindow(NOW)).isTrue();
  }

  @Test
  void a_concurrent_insert_race_on_the_unique_constraint_is_resolved_by_re_reading() {
    Bot bot = voiceBot();
    when(clock.now()).thenReturn(NOW);
    when(bots.findByWhatsappNumber(CALLED)).thenReturn(Optional.of(bot));
    // First read (the pre-insert check) finds nothing; a concurrent call wins the insert race,
    // so this call's own save() fails on the unique constraint and it must re-read to find the
    // winner's row rather than surface a 500.
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any()))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(existingConversation()));
    // Only the racing INSERT fails on the constraint; the save that follows (stamping the inbound
    // call on the winner's row — an update of an existing row) has no constraint to race on.
    when(conversations.save(any()))
        .thenThrow(new RuntimeException("duplicate key value violates unique constraint"))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(ids.newId()).thenReturn("id-race-loser");

    BuildVoiceSessionContextService service =
        new BuildVoiceSessionContextService(bots, conversations, foodOrdering, ids, clock);

    VoiceSessionContext ctx = service.build(command(CALLED, CALLER));

    assertThat(ctx.conversationId()).isEqualTo("conv-1");
  }

  // --- remindersEnabled: tells the agent (and, downstream, agent.py) whether the reminder tool
  // exists on this call — the same gating shape place_order gets from a non-empty catalog ---------

  @Test
  void reminders_enabled_reflects_the_bots_daily_reminder_setting() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));
    assertThat(ctx.remindersEnabled()).isTrue();
  }

  @Test
  void reminders_are_not_enabled_when_the_bot_never_configured_them() {
    VoiceSessionContext ctx =
        serviceFor(voiceBotWithoutReminders()).build(command(CALLED, CALLER));
    assertThat(ctx.remindersEnabled()).isFalse();
  }

  // --- the positive capability boundary: this is what closes the hole the earlier incident
  // exposed — the preamble used to only ever say what the agent CANNOT do, one case at a time, so
  // every new gap (reminders, before this task) had to be discovered in production first. ---------

  @Test
  void instructions_state_a_positive_capability_boundary_and_forbid_promising_beyond_it() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("SOLO PUEDES");
    assertThat(ctx.instructions()).contains("No prometas nada fuera de esta lista");
    // Reminders ARE enabled on this fixture (voiceBot() configures them) — the boundary must
    // list the capability the tool gate below is about to actually offer.
    assertThat(ctx.instructions()).contains("recordatorio");
  }

  @Test
  void the_capability_boundary_omits_reminders_when_the_bot_never_enabled_them() {
    VoiceSessionContext ctx =
        serviceFor(voiceBotWithoutReminders()).build(command(CALLED, CALLER));

    assertThat(ctx.remindersEnabled()).isFalse();
    // The boundary must never offer a capability the /session response itself says is off —
    // that would be the exact overpromise this whole task exists to close.
    String boundary = ctx.instructions().substring(ctx.instructions().indexOf("SOLO PUEDES"));
    assertThat(boundary).doesNotContain("recordatorio");
  }

  @Test
  void a_save_failure_that_is_not_a_race_is_rethrown() {
    Bot bot = voiceBot();
    when(clock.now()).thenReturn(NOW);
    when(bots.findByWhatsappNumber(CALLED)).thenReturn(Optional.of(bot));
    // Both reads come back empty: the save failure was a real error, not a lost race, so it must
    // surface rather than be swallowed.
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    RuntimeException dbDown = new RuntimeException("connection refused");
    when(conversations.save(any())).thenThrow(dbDown);
    when(ids.newId()).thenReturn("id-x");

    BuildVoiceSessionContextService service =
        new BuildVoiceSessionContextService(bots, conversations, foodOrdering, ids, clock);

    assertThatThrownBy(() -> service.build(command(CALLED, CALLER))).isSameAs(dbDown);
  }

  @Test
  void the_agent_is_told_to_greet_once_and_never_replay_the_welcome() {
    // A real caller said "ok" during the greeting and the agent replayed the whole welcome from
    // the top. That is not an interruption bug: bots.personality carries a MANDATORY welcome
    // router that fires whenever a message is "vague", which is correct on WhatsApp and wrong on
    // a phone call. The voice preamble has to override it.
    VoiceSessionContext ctx = service().build(command("34600000091", "34600000092"));

    assertThat(ctx.instructions()).contains("Saluda UNA SOLA VEZ");
    assertThat(ctx.instructions()).contains("no repitas el saludo");
  }

  @Test
  void the_greeting_discloses_the_ai_in_one_short_sentence() {
    // Art. 50 is satisfied by saying it, not by saying it at length: the first live call opened
    // with disclosure plus the whole closure notice plus an offer of handoff, which is tiring to
    // listen to. Disclosure stays; the sermon goes.
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.greetingInstruction()).contains("UNA sola frase corta");
    assertThat(ctx.greetingInstruction()).contains("asistente virtual de");
    assertThat(ctx.instructions()).contains("Nunca digas que eres una persona");
  }

  @Test
  void a_closure_is_described_as_holidays_and_carries_the_owners_own_note() {
    // "cerrado temporalmente" reads as trouble, or as closed for good. A caller heard exactly
    // that and said so. The word vacaciones has to be spoken, and the owner's note is where the
    // return date lives.
    VoiceSessionContext ctx = onVacationService().build(command(CALLED, CALLER));

    assertThat(ctx.onVacation()).isTrue();
    assertThat(ctx.instructions()).contains("VACACIONES");
    assertThat(ctx.instructions()).doesNotContain("cerrado temporalmente");
    assertThat(ctx.greetingInstruction()).contains("de vacaciones");
  }

  @Test
  void the_agent_is_told_to_follow_the_callers_language() {
    // gpt-realtime is natively multilingual and transcription is not pinned to a language — the
    // only thing keeping the agent in Spanish was this preamble being written in Spanish and
    // never saying it could switch. The AI disclosure must follow the caller's language too, or
    // it stops informing the person it exists for.
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("IDIOMA");
    assertThat(ctx.instructions()).contains("portugues de Brasil");
    assertThat(ctx.instructions()).contains("Traduce tambien la frase de que eres un asistente");
  }

  @Test
  void a_spain_based_bot_is_told_to_speak_peninsular_spanish() {
    // "Spanish" is not one language to a listener in Castellón. Derived from the bot's timezone
    // so a future Latin American tenant is not told to say "vosotros".
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("español de España");
    assertThat(ctx.instructions()).contains("vosotros");
    assertThat(ctx.voiceInstructions()).contains("acento de España");
  }

  @Test
  void a_bot_with_only_its_business_timezone_in_spain_still_gets_the_peninsular_accent() {
    // The feature zones (reminder, cutoff, hours) are optional; bots.timezone is not. A Madrid
    // bot that never configured a feature zone must not fall back to a Latin American accent.
    Bot bot = zonelessVoiceBot();
    bot.setTimezone("Europe/Madrid", NOW);

    VoiceSessionContext ctx = serviceFor(bot).build(command(CALLED, CALLER));

    assertThat(ctx.voiceInstructions()).contains("acento de España");
  }

  @Test
  void a_latin_american_bot_is_not_told_to_sound_peninsular() {
    Bot bot = zonelessVoiceBot();
    bot.setTimezone("America/Mexico_City", NOW);

    VoiceSessionContext ctx = serviceFor(bot).build(command(CALLED, CALLER));

    assertThat(ctx.voiceInstructions()).doesNotContain("acento de España").doesNotContain("vosotros");
  }

  @Test
  void the_voice_is_told_to_sound_cheerful_but_to_soften_for_an_upset_caller() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.voiceInstructions()).contains("TONO DE VOZ").contains("alegre").contains("empatía");
    assertThat(ctx.instructions()).contains("TONO DE VOZ");
  }

  @Test
  void switching_back_to_a_previous_language_must_not_produce_a_mix() {
    // Reported from a live call: switching from Brazilian Portuguese back to Spanish produced a
    // blend of the two. The original rule covered switching *to* a language and said nothing
    // about switching back, and Spanish/Portuguese are close enough that the model bleeds
    // between them unless told not to.
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("UN SOLO idioma");
    assertThat(ctx.instructions()).contains("VUELVE a un idioma anterior");
    assertThat(ctx.instructions()).contains("portuñol");
  }

  @Test
  void instructions_carry_what_the_bot_remembers_about_the_caller() {
    BuildVoiceSessionContextService service = service();
    Conversation conv = Conversation.start(
        ConversationId.of("conv-1"), BOT_ID,
        WhatsappJid.of(CALLER + "@s.whatsapp.net"), NOW.minusSeconds(86400));
    conv.rememberFact("delivery address", "Calle Alicante 18, 3B", NOW.minusSeconds(3600));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.of(conv));

    VoiceSessionContext ctx = service.build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("CUSTOMER MEMORY:");
    assertThat(ctx.instructions()).contains("- delivery address: Calle Alicante 18, 3B");
  }

  @Test
  void instructions_carry_no_memory_section_when_nothing_is_remembered() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).doesNotContain("CUSTOMER MEMORY:");
  }

  // --- GPT-Live split (spec 2026-09-14): the voice model never sees tools or ids ------------

  @Test
  void voice_instructions_carry_the_persona_prices_and_disclosure_but_no_ids_or_tool_names() {
    VoiceSessionContext ctx = serviceWithCatalog().build(command(CALLED, CALLER));

    assertThat(ctx.voiceInstructions()).contains("Casa Ejemplo");          // personality
    assertThat(ctx.voiceInstructions()).contains("asistente virtual");     // disclosure
    assertThat(ctx.voiceInstructions()).contains("11,50 €").contains("9,90 €");
    assertThat(ctx.voiceInstructions()).contains("Feijoada Leve");
    for (var item : ctx.catalog()) {
      assertThat(ctx.voiceInstructions()).doesNotContain(item.sellableId());
    }
    assertThat(ctx.voiceInstructions())
        .doesNotContain("place_order")
        .doesNotContain("schedule_reminder")
        .doesNotContain("request_human_handoff");
    // the delegation contract: never claim delegated work is done before the backend says so
    assertThat(ctx.voiceInstructions()).contains("NUNCA digas que un pedido");
  }

  @Test
  void backend_instructions_carry_every_id_the_tool_names_and_the_ordering_rules() {
    VoiceSessionContext ctx = serviceWithCatalog().build(command(CALLED, CALLER));

    for (var item : ctx.catalog()) {
      assertThat(ctx.backendInstructions()).contains(item.sellableId()).contains(item.name());
    }
    assertThat(ctx.backendInstructions())
        .contains("place_order")
        .contains("request_human_handoff")
        .contains("sistema de apoyo");
    // The backend cannot speak or hear: the read-back and the explicit yes happened on the voice
    // side before the delegation. Telling it to "repite el pedido en voz alta" would make a
    // literal-minded model refuse to call the tool.
    assertThat(ctx.backendInstructions())
        .contains("sin volver a pedir confirmación")
        .doesNotContain("repite el pedido completo en voz alta");
    // the realtime prompt is untouched by the split
    assertThat(ctx.instructions()).contains("place_order");
  }

  @Test
  void a_bot_without_a_catalog_tells_the_voice_model_it_cannot_take_orders() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.voiceInstructions()).contains("No puedes cobrar ni cerrar pedidos");
    assertThat(ctx.voiceInstructions()).doesNotContain("Sí puedes cerrar el pedido");
    assertThat(ctx.backendInstructions()).doesNotContain("place_order");
  }

  @Test
  void every_prompt_lets_the_agent_end_the_call_once_the_caller_is_done() {
    // Until 2026-09-14 the agent never hung up: the SIP leg stayed open until the caller did,
    // which on GPT-Live is billed per second. The tool-holding prompts name end_call; the voice
    // model, which holds no tools, asks its backend.
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("end_call").contains("despídete");
    assertThat(ctx.backendInstructions()).contains("end_call");
    assertThat(ctx.voiceInstructions()).doesNotContain("end_call");
    assertThat(ctx.backendInstructions()).contains("sistema de apoyo").contains("colgar la llamada");
  }

  @Test
  void the_voice_prompt_carries_a_delegation_policy_in_the_shape_gpt_live_is_documented_to_follow() {
    // 2026-09-16: two live calls (traced) showed the voice model never delegating ANYTHING —
    // it answered the whole call itself and said goodbye itself, so end_call never ran. OpenAI's
    // GPT-Live prompting guide: nothing in the config forces delegation; the voice prompt must
    // carry a "Delegation policy" with three labelled lists — backend tools, delegate when, do
    // not delegate when — or the model answers itself. The prose contract + capability list we
    // had is not that shape. Hanging up must be a backend tool AND a delegate-when trigger.
    VoiceSessionContext ctx = serviceWithCatalog().build(command(CALLED, CALLER));
    String voice = ctx.voiceInstructions();

    int tools = voice.indexOf("Herramientas de tu sistema:");
    int when = voice.indexOf("Delega a tu sistema cuando:");
    int whenNot = voice.indexOf("No delegues a tu sistema cuando:");
    assertThat(tools).isGreaterThan(-1);
    assertThat(when).isGreaterThan(tools);
    assertThat(whenNot).isGreaterThan(when);

    String toolsBlock = voice.substring(tools, when);
    assertThat(toolsBlock).contains("Pedidos:").contains("Avisos:").contains("Colgar:");
    String whenBlock = voice.substring(when, whenNot);
    assertThat(whenBlock)
        .contains("confirme un pedido")
        .contains("se despida")
        .contains("delega colgar");
    String whenNotBlock = voice.substring(whenNot);
    assertThat(whenNotBlock).contains("menú").contains("saludo");
    // the two standing rules survive the restructure
    assertThat(voice).contains("NUNCA digas que un pedido");
    assertThat(voice).contains("Nunca cuelgues a mitad de una gestión");
    // still no tool names for the voice model
    assertThat(voice).doesNotContain("end_call").doesNotContain("place_order");
  }

  @Test
  void the_delegation_policy_lists_only_the_capabilities_this_call_actually_has() {
    // No catalog and reminders never configured: the policy must not offer orders or reminders
    // — the same overpromise guard the capability boundary has always had.
    VoiceSessionContext ctx =
        serviceFor(voiceBotWithoutReminders()).build(command(CALLED, CALLER));
    String voice = ctx.voiceInstructions();

    assertThat(voice).contains("Herramientas de tu sistema:");
    assertThat(voice).doesNotContain("Pedidos:").doesNotContain("Recordatorios:");
    assertThat(voice).contains("Avisos:").contains("Colgar:");
  }

  @Test
  void vacation_reaches_both_the_voice_model_and_the_backend_model() {
    VoiceSessionContext ctx = onVacationServiceWithCatalog().build(command(CALLED, CALLER));

    assertThat(ctx.voiceInstructions()).contains("VACACIONES");
    assertThat(ctx.backendInstructions()).contains("VACACIONES").contains("no registres pedidos");
  }

  @Test
  void a_supervisor_note_reaches_every_prompt_of_the_call_and_is_consumed_there() {
    BuildVoiceSessionContextService service = service();
    Conversation conv = Conversation.start(
        ConversationId.of("conv-1"), BOT_ID,
        WhatsappJid.of(CALLER + "@s.whatsapp.net"), NOW.minusSeconds(86400));
    conv.leaveSupervisorNote("apologise first", NOW.minusSeconds(60));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.of(conv));

    VoiceSessionContext ctx = service.build(command(CALLED, CALLER));

    assertThat(ctx.instructions()).contains("SUPERVISOR NOTE").contains("apologise first");
    assertThat(ctx.voiceInstructions()).contains("apologise first");
    assertThat(ctx.backendInstructions()).contains("apologise first");
    org.mockito.Mockito.verify(conversations)
        .clearSupervisorNote(ConversationId.of("conv-1"), NOW.minusSeconds(60));
  }

  @Test
  void without_a_note_the_call_prompts_say_nothing_about_a_supervisor() {
    VoiceSessionContext ctx = service().build(command(CALLED, CALLER));

    assertThat(ctx.instructions() + ctx.voiceInstructions() + ctx.backendInstructions())
        .doesNotContain("SUPERVISOR NOTE");
  }
}
