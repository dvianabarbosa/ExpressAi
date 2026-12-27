package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.CheckWabaSubscriptionsUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CheckWabaSubscriptionsServiceTest {

  private static final Instant NOW = Instant.parse("2026-10-22T10:00:00Z");
  private static final UserId OWNER = UserId.of("user-1");

  @Mock private BotRepository bots;
  @Mock private WabaAppSubscriptionGateway subscription;

  private CheckWabaSubscriptionsService service;

  @BeforeEach
  void setUp() {
    service = new CheckWabaSubscriptionsService(bots, subscription, OwnerFixtures.OFF, org.mockito.Mockito.mock(com.expressai.application.port.out.ManagerLinks.class));
  }

  private static Bot connected(String id, String wabaId) {
    Bot bot = Bot.create(BotId.of(id), OWNER, "Bot " + id, "Friendly", NOW);
    if (wabaId != null) {
      bot.setWhatsappBusinessAccountId(wabaId, NOW);
    }
    bot.attachWhatsappPhoneNumber("PNID_" + id, "+3460000000" + id.length(), NOW);
    return bot;
  }

  @Test
  void leavesASubscribedWabaAlone() {
    when(bots.findAllWhatsappConnected()).thenReturn(List.of(connected("a", "WABA_1")));
    when(subscription.isAppSubscribed("WABA_1")).thenReturn(true);

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 0, 0, 0));
    verify(subscription, never()).subscribeApp(any());
  }

  @Test
  void resubscribesAWabaTheAppIsMissingFrom() {
    when(bots.findAllWhatsappConnected()).thenReturn(List.of(connected("a", "WABA_1")));
    when(subscription.isAppSubscribed("WABA_1")).thenReturn(false);

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 1, 0, 0));
    verify(subscription).subscribeApp("WABA_1");
  }

  @Test
  void checksASharedWabaOnce() {
    when(bots.findAllWhatsappConnected())
        .thenReturn(List.of(connected("a", "WABA_1"), connected("b", "WABA_1")));
    when(subscription.isAppSubscribed("WABA_1")).thenReturn(false);

    Result result = service.run();

    assertThat(result.checked()).isEqualTo(1);
    verify(subscription, times(1)).isAppSubscribed("WABA_1");
    verify(subscription, times(1)).subscribeApp("WABA_1");
  }

  @Test
  void anUnreadableWabaIsReportedAndDoesNotStopTheOthers() {
    when(bots.findAllWhatsappConnected())
        .thenReturn(List.of(connected("a", "WABA_LOST"), connected("b", "WABA_2")));
    when(subscription.isAppSubscribed("WABA_LOST"))
        .thenThrow(new RuntimeException("(#100) 33"));
    when(subscription.isAppSubscribed("WABA_2")).thenReturn(false);

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(2, 1, 1, 0));
    verify(subscription, never()).subscribeApp("WABA_LOST");
    verify(subscription).subscribeApp("WABA_2");
  }

  @Test
  void aFailedResubscribeIsCounted() {
    when(bots.findAllWhatsappConnected()).thenReturn(List.of(connected("a", "WABA_1")));
    when(subscription.isAppSubscribed("WABA_1")).thenReturn(false);
    doThrow(new RuntimeException("graph 500")).when(subscription).subscribeApp("WABA_1");

    assertThat(service.run()).isEqualTo(new Result(1, 0, 1, 0));
  }

  @Test
  void countsConnectedBotsWithoutAWabaIdWithoutCallingMeta() {
    when(bots.findAllWhatsappConnected()).thenReturn(List.of(connected("a", null)));

    assertThat(service.run()).isEqualTo(new Result(0, 0, 0, 1));
    verifyNoInteractions(subscription);
  }
}
