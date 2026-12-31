package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.port.in.CreateBotUseCase;
import com.expressai.application.port.in.CreateBotUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.exception.PlanLimitExceededException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CreateBotServiceTest {

  private static final Instant NOW = Instant.parse("2026-04-29T12:00:00Z");

  @Mock private BotRepository bots;
  @Mock private IntegrationRepository integrations;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;
  @Mock private com.expressai.application.port.in.AnnounceChannelUseCase announceChannel;
  @Mock private SubscriptionRepository subscriptions;

  private CreateBotUseCase service;

  @BeforeEach
  void setUp() {
    service =
        new CreateBotService(
            bots,
            integrations,
            ids,
            clock,
            PlanResolver.of(subscriptions, Plan.FREE),
            new ProductFlavorPolicy("EXPRESSAI"),
            announceChannel, OwnerFixtures.OFF, null);
  }

  private static Command cmd(String avatar) {
    return new Command(
        UserId.of("user-1"), "Helper", "Friendly", avatar,
        "PHONE_NUMBER_ID_123", "+15551234567");
  }

  @Test
  void createsBotBoundToSuppliedWabaPhoneNumber() {
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("bot-1", "int-1", "int-2");
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(integrations.save(any(Integration.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot bot = service.create(cmd(null));

    assertThat(bot.id().value()).isEqualTo("bot-1");
    assertThat(bot.ownerId()).isEqualTo(UserId.of("user-1"));
    assertThat(bot.name()).isEqualTo("Helper");
    assertThat(bot.personality()).isEqualTo("Friendly");
    assertThat(bot.avatarUrl()).isEmpty();
    assertThat(bot.whatsappPhoneNumberId()).contains("PHONE_NUMBER_ID_123");
    assertThat(bot.whatsappNumber()).contains("+15551234567");
    assertThat(bot.status()).isEqualTo(BotStatus.CONNECTED);

    verify(bots).save(any(Bot.class));
    verify(announceChannel).announce(any(), org.mockito.ArgumentMatchers.eq(
        com.expressai.domain.enums.ConversationChannel.WHATSAPP));
  }

  @Test
  void createsTwoPlaceholderIntegrationsForGoogleCalendarAndGmail() {
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("bot-1", "int-1", "int-2");
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(integrations.save(any(Integration.class))).thenAnswer(inv -> inv.getArgument(0));

    service.create(cmd(null));

    ArgumentCaptor<Integration> captor = ArgumentCaptor.forClass(Integration.class);
    verify(integrations, times(2)).save(captor.capture());

    assertThat(captor.getAllValues())
        .extracting(Integration::type)
        .containsExactlyInAnyOrder(IntegrationType.GOOGLE_CALENDAR, IntegrationType.GMAIL);
    assertThat(captor.getAllValues())
        .allMatch(i -> !i.isEnabled())
        .allMatch(i -> i.tokens().isEmpty());
  }

  @Test
  void appliesAvatarWhenProvided() {
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("bot-1", "int-1", "int-2");
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(integrations.save(any(Integration.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot bot = service.create(cmd("https://cdn.example/a.png"));

    assertThat(bot.avatarUrl()).contains("https://cdn.example/a.png");
  }

  @Test
  void treatsBlankAvatarAsAbsent() {
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("bot-1", "int-1", "int-2");
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(integrations.save(any(Integration.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot bot = service.create(cmd("   "));

    assertThat(bot.avatarUrl()).isEmpty();
  }

  @Test
  void rejectsBlankWhatsappPhoneNumberId() {
    assertThatThrownBy(() -> new Command(
        UserId.of("user-1"), "Helper", "Friendly", null, " ", "+15551234567"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsBlankName() {
    assertThatThrownBy(() -> service.create(new Command(
        UserId.of("user-1"), "  ", "Friendly", null,
        "PHONE_NUMBER_ID_123", "+15551234567")))
        .isInstanceOf(IllegalArgumentException.class);

    verifyNoInteractions(bots, integrations);
  }

  @Test
  void rejectsBlankPersonality() {
    assertThatThrownBy(() -> service.create(new Command(
        UserId.of("user-1"), "Helper", "", null,
        "PHONE_NUMBER_ID_123", "+15551234567")))
        .isInstanceOf(IllegalArgumentException.class);

    verifyNoInteractions(bots, integrations);
  }

  @Test
  void rejectsNullOwner() {
    assertThatThrownBy(() -> new Command(
        null, "Helper", "Friendly", null,
        "PHONE_NUMBER_ID_123", "+15551234567"))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void rejectsCreatingBotBeyondPlanBotLimit() {
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("bot-1");
    // FREE plan by default (maxBots = 1); the owner already has one bot.
    when(bots.findByOwner(UserId.of("user-1")))
        .thenReturn(List.of(
            Bot.create(BotId.of("existing"), UserId.of("user-1"), "Old", "Bot", NOW)));

    assertThatThrownBy(() -> service.create(cmd(null)))
        .isInstanceOf(PlanLimitExceededException.class);

    verify(bots, never()).save(any(Bot.class));
    verifyNoInteractions(integrations);
    org.mockito.Mockito.verifyNoInteractions(announceChannel);
  }

  @Test
  void createsSecondBotWhenDefaultPlanIsBusiness() {
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("bot-2", "int-1", "int-2");
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    when(integrations.save(any(Integration.class))).thenAnswer(inv -> inv.getArgument(0));
    when(subscriptions.findByUserId(UserId.of("user-1"))).thenReturn(Optional.empty());

    CreateBotService businessService =
        new CreateBotService(
            bots,
            integrations,
            ids,
            clock,
            PlanResolver.of(subscriptions, Plan.BUSINESS),
            new ProductFlavorPolicy("EXPRESSAI"),
            announceChannel, OwnerFixtures.OFF, null);

    Bot bot = businessService.create(cmd(null));

    assertThat(bot.id().value()).isEqualTo("bot-2");
    verify(bots).save(any(Bot.class));
  }

  @Test
  void refusesManagerNumber() {
    service = new CreateBotService(
            bots,
            integrations,
            ids,
            clock,
            PlanResolver.of(subscriptions, Plan.FREE),
            new ProductFlavorPolicy("EXPRESSAI"),
            announceChannel, new ManagerNumber(cmd(null).whatsappPhoneNumberId(), "34555", ""), null);
    assertThatThrownBy(() -> service.create(cmd(null)))
        .isInstanceOf(com.expressai.domain.exception.AssistantConflictException.class);
    verify(bots, never()).save(any());
  }

  @Test
  void administratorComesFirst() {
    var links = org.mockito.Mockito.mock(com.expressai.application.port.out.ManagerLinks.class);
    var number = new ManagerNumber("manager", "34555", "");
    var user = UserId.of("user-1");
    var draft = new CreateBotUseCase.DraftCommand(user, "Helper", "Friendly", null);
    when(ids.newId()).thenReturn("bot-1", "int-1", "int-2");
    when(clock.now()).thenReturn(NOW);
    when(links.byUser(user)).thenReturn(Optional.empty());
    for (String flavor : List.of("EXPRESSAI", "HR")) {
      service = new CreateBotService(bots, integrations, ids, clock,
          PlanResolver.of(subscriptions, Plan.BUSINESS), new ProductFlavorPolicy(flavor),
          announceChannel, number, links);
      if (flavor.equals("HR")) continue;
      assertThatThrownBy(() -> service.createDraft(draft)).isInstanceOfSatisfying(
          com.expressai.domain.exception.AssistantConflictException.class,
          e -> assertThat(e.code()).isEqualTo("manager_link_required"));
      assertThatThrownBy(() -> service.create(cmd(null))).isInstanceOfSatisfying(
          com.expressai.domain.exception.AssistantConflictException.class,
          e -> assertThat(e.code()).isEqualTo("manager_link_required"));
      verify(bots, never()).save(any());
      verify(bots, never()).saveDraft(any(), any());
    }
    // HR is exempt.
    when(bots.saveDraft(any(), any())).thenAnswer(inv -> inv.getArgument(0));
    assertThat(service.createDraft(draft)).isNotNull();
  }
}
