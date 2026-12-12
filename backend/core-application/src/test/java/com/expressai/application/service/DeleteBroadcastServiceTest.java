package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Broadcast;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DeleteBroadcastServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-03T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final BroadcastId BC_ID = BroadcastId.of("bc_1");

  private BotRepository bots;
  private BroadcastRepository broadcasts;
  private DeleteBroadcastService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    broadcasts = mock(BroadcastRepository.class);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(Bot.create(BOT_ID, OWNER, "Bot", "p", NOW)));
    service = new DeleteBroadcastService(bots, broadcasts);
  }

  private Broadcast broadcast(BotId botId) {
    return Broadcast.rehydrate(BC_ID, botId, "promo", "es", List.of(), List.of(), NOW, List.of());
  }

  @Test
  void deletesOwnedCampaign() {
    when(broadcasts.findById(BC_ID)).thenReturn(Optional.of(broadcast(BOT_ID)));

    service.delete(OWNER, BOT_ID, BC_ID);

    verify(broadcasts).delete(BC_ID);
  }

  @Test
  void rejectsNonOwner() {
    assertThatThrownBy(() -> service.delete(UserId.of("intruder"), BOT_ID, BC_ID))
        .isInstanceOf(BotOwnershipException.class);
    verify(broadcasts, never()).delete(BC_ID);
  }

  @Test
  void rejectsCampaignBelongingToAnotherBot() {
    when(broadcasts.findById(BC_ID)).thenReturn(Optional.of(broadcast(BotId.of("other_bot"))));

    assertThatThrownBy(() -> service.delete(OWNER, BOT_ID, BC_ID))
        .isInstanceOf(NoSuchElementException.class);
    verify(broadcasts, never()).delete(BC_ID);
  }
}
