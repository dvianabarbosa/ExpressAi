package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.RequestAutomationUseCase.Command;
import com.expressai.application.port.out.AutomationRequestRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.AutomationRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.AutomationRequestStatus;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RequestAutomationServiceTest {

  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final UserId STRANGER = UserId.of("u_2");
  private static final Instant NOW = Instant.parse("2026-06-13T10:00:00Z");

  @Mock private BotRepository bots;
  @Mock private AutomationRequestRepository requests;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private RequestAutomationService service;

  @BeforeEach
  void setUp() {
    service = new RequestAutomationService(bots, requests, ids, clock);
  }

  private Bot hrBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "ExpressHr", "Helpful", NOW);
    bot.setCategory(BotCategory.HR, NOW);
    return bot;
  }

  @Test
  void filesPendingRequestSnapshottingBotCategory() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(hrBot()));
    when(ids.newId()).thenReturn("ar_1");
    when(clock.now()).thenReturn(NOW);
    when(requests.save(any())).thenAnswer(inv -> inv.getArgument(0));

    AutomationRequest result =
        service.request(new Command(OWNER, BOT_ID, "Onboarding replies for new employees"));

    assertThat(result.id()).isEqualTo("ar_1");
    assertThat(result.botCategory()).isEqualTo(BotCategory.HR);
    assertThat(result.status()).isEqualTo(AutomationRequestStatus.PENDING);
    assertThat(result.description()).isEqualTo("Onboarding replies for new employees");
  }

  @Test
  void rejectsNonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(hrBot()));

    assertThatThrownBy(() ->
        service.request(new Command(STRANGER, BOT_ID, "something")))
        .isInstanceOf(BotOwnershipException.class);
  }

  @Test
  void rejectsBlankDescription() {
    assertThatThrownBy(() -> new Command(OWNER, BOT_ID, "  "))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
