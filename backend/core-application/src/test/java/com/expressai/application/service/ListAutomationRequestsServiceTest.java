package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ListAutomationRequestsUseCase.Command;
import com.expressai.application.port.out.AutomationRequestRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.domain.entity.AutomationRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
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
class ListAutomationRequestsServiceTest {

  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final UserId STRANGER = UserId.of("u_2");
  private static final Instant NOW = Instant.parse("2026-06-13T10:00:00Z");

  @Mock private BotRepository bots;
  @Mock private AutomationRequestRepository requests;

  private ListAutomationRequestsService service;

  @BeforeEach
  void setUp() {
    service = new ListAutomationRequestsService(bots, requests);
  }

  private Bot bot() {
    return Bot.create(BOT_ID, OWNER, "ExpressHr", "Helpful", NOW);
  }

  @Test
  void returnsTheBotsRequestsForTheOwner() {
    AutomationRequest req = AutomationRequest.open(
        "ar_1", BOT_ID, OWNER, BotCategory.HR, "onboarding replies", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(requests.findByBot(BOT_ID)).thenReturn(List.of(req));

    assertThat(service.list(new Command(OWNER, BOT_ID))).containsExactly(req);
  }

  @Test
  void rejectsNonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    assertThatThrownBy(() -> service.list(new Command(STRANGER, BOT_ID)))
        .isInstanceOf(BotOwnershipException.class);
  }
}
