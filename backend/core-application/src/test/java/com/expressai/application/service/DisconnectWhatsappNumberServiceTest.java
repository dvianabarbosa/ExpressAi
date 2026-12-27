package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.DisconnectWhatsappNumberUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DisconnectWhatsappNumberServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-01T10:00:00Z");
  private static final UserId OWNER = UserId.of("user-1");
  private static final BotId BOT = BotId.of("bot-1");

  @Mock private BotRepository bots;
  @Mock private WabaAppSubscriptionGateway subscription;
  @Mock private Clock clock;

  private DisconnectWhatsappNumberService service;

  @BeforeEach
  void setUp() {
    service = new DisconnectWhatsappNumberService(bots, subscription, clock, OwnerFixtures.OFF, org.mockito.Mockito.mock(com.expressai.application.port.out.ManagerLinks.class));
  }

  /** A bot connected in coexistence mode with a WABA and phone number bound. */
  private static Bot connectedBot() {
    Bot bot = Bot.create(BOT, OWNER, "Concierge", "Friendly", NOW.minusSeconds(3600));
    bot.setWhatsappBusinessAccountId("WABA_1", NOW.minusSeconds(3600));
    bot.attachWhatsappPhoneNumber("PNID_1", "+34600000000", NOW.minusSeconds(3600));
    bot.setCoexistence(true, NOW.minusSeconds(3600));
    return bot;
  }

  private static Command cmd() {
    return new Command(OWNER, BOT);
  }

  @Test
  void unsubscribesFromMetaAndClearsBindingAndDisconnects() {
    Bot bot = connectedBot();
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot result = service.disconnect(cmd());

    assertThat(result.status()).isEqualTo(BotStatus.DISCONNECTED);
    assertThat(result.whatsappPhoneNumberId()).isEmpty();
    assertThat(result.whatsappBusinessAccountId()).isEmpty();
    assertThat(result.whatsappNumber()).isEmpty();
    assertThat(result.isCoexistence()).isFalse();

    verify(subscription).unsubscribeApp("WABA_1");
    verify(bots).save(any(Bot.class));
  }

  @Test
  void keepsTheSubscriptionWhenAnotherBotStillUsesTheWaba() {
    Bot bot = connectedBot();
    Bot neighbour = Bot.create(BotId.of("bot-2"), OWNER, "Other", "Friendly", NOW);
    neighbour.setWhatsappBusinessAccountId("WABA_1", NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(bots.findByWhatsappBusinessAccountId("WABA_1")).thenReturn(List.of(bot, neighbour));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot result = service.disconnect(cmd());

    assertThat(result.status()).isEqualTo(BotStatus.DISCONNECTED);
    verify(subscription, never()).unsubscribeApp(any());
    verify(bots).save(any(Bot.class));
  }

  @Test
  void unsubscribesWhenTheLeavingBotIsTheLastOnTheWaba() {
    Bot bot = connectedBot();
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(bots.findByWhatsappBusinessAccountId("WABA_1")).thenReturn(List.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    service.disconnect(cmd());

    verify(subscription).unsubscribeApp("WABA_1");
  }

  @Test
  void clearsBindingEvenWhenMetaUnsubscribeFails() {
    Bot bot = connectedBot();
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    doThrow(new RuntimeException("graph 500")).when(subscription).unsubscribeApp("WABA_1");

    Bot result = service.disconnect(cmd());

    // Best-effort: the Graph failure is swallowed and the local unbind still persists.
    assertThat(result.status()).isEqualTo(BotStatus.DISCONNECTED);
    assertThat(result.whatsappPhoneNumberId()).isEmpty();
    verify(bots).save(any(Bot.class));
  }

  @Test
  void isIdempotentWhenBotNotConnected() {
    Bot bot = Bot.create(BOT, OWNER, "Concierge", "Friendly", NOW); // never connected
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));

    Bot result = service.disconnect(cmd());

    assertThat(result).isSameAs(bot);
    assertThat(result.status()).isEqualTo(BotStatus.CREATED);
    verifyNoInteractions(subscription);
    verify(bots, never()).save(any(Bot.class));
  }

  @Test
  void rejectsBotOwnedByAnotherUser() {
    Bot bot = Bot.create(BOT, UserId.of("someone-else"), "Concierge", "Friendly", NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.disconnect(cmd())).isInstanceOf(BotOwnershipException.class);

    verifyNoInteractions(subscription);
    verify(bots, never()).save(any(Bot.class));
  }

  @Test void managerKeepsSubscriptionAndRepairsItWithoutBots() {
    var manager = new ManagerNumber("PNID_1", "34999", "WABA_1", BOT.value());
    var links = org.mockito.Mockito.mock(com.expressai.application.port.out.ManagerLinks.class);
    service = new DisconnectWhatsappNumberService(bots, subscription, clock, manager, links);
    when(bots.findById(BOT)).thenReturn(Optional.of(connectedBot()));
    when(clock.now()).thenReturn(NOW);
    service.disconnect(cmd());
    verify(subscription, never()).unsubscribeApp(any());
    new CheckWabaSubscriptionsService(bots, subscription, manager, links).run();
    verify(subscription).subscribeApp("WABA_1");
  }

  @Test void disconnectingLastSiblingPreservesLearnedManagerWaba() {
    var manager = new ManagerNumber("PNID_1", "34999", "", BOT.value());
    var links = org.mockito.Mockito.mock(com.expressai.application.port.out.ManagerLinks.class);
    service = new DisconnectWhatsappNumberService(bots, subscription, clock, manager, links);
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(connectedBot()));
    service.disconnect(cmd());
    verify(links).retainWaba("WABA_1");
    var other = Bot.create(BotId.of("other"), OWNER, "Other", "p", NOW);
    other.setWhatsappBusinessAccountId("WABA_1", NOW);
    other.attachWhatsappPhoneNumber("PNID_2", null, NOW);
    when(bots.findById(other.id())).thenReturn(Optional.of(other));
    when(links.managerWaba()).thenReturn(Optional.of("WABA_1"));
    service.disconnect(new Command(OWNER, other.id()));
    verify(subscription, never()).unsubscribeApp(any());
    new CheckWabaSubscriptionsService(bots, subscription, manager, links).run();
    verify(subscription).subscribeApp("WABA_1");
  }
}
