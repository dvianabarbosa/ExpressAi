package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.AssistantNotFoundException;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class InstructionVersionsServiceTest {
  private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");
  private static final UserId OWNER = UserId.of("u");
  private static final BotId BOT = BotId.of("b");
  private final BotRepository bots = mock(BotRepository.class);
  private final InstructionVersionRepository versions = mock(InstructionVersionRepository.class);

  private InstructionVersionsService history(String name) {
    var flavor = new ProductFlavorPolicy(name);
    when(bots.findById(BOT)).thenReturn(Optional.of(Bot.create(BOT, OWNER, "Bot", "live", NOW)));
    return new InstructionVersionsService(bots, versions, flavor,
        new UpdateBotSettingsService(bots, () -> NOW, flavor, mock(RefreshWebsiteKnowledgeUseCase.class),
            mock(WabaAppSubscriptionGateway.class), org.mockito.Mockito.mock(com.expressai.application.port.out.WabaPhoneNumberDirectory.class), versions, () -> "new", (id, change) -> change.get()));
  }

  @Test
  void dashboardRestoreIsItselfUndoable() {
    var history = history("EXPRESSAI");
    var previous = new InstructionVersion("v", BOT, "prior", Source.MANAGER, NOW.minusSeconds(5));
    when(versions.recent(BOT, 50)).thenReturn(List.of(previous));
    when(versions.find(BOT, "v")).thenReturn(Optional.of(previous));
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));
    assertThat(history.list(OWNER, BOT).versions()).containsExactly(previous);
    assertThat(history.restore(OWNER, BOT, "v")).isEqualTo("prior");
    verify(versions).insert(new InstructionVersion("new", BOT, "live", Source.RESTORE, NOW));
  }

  @Test
  void checksAccountBeforeLookupAndScopesVersionByBot() {
    var history = history("EXPRESSAI");
    var other = UserId.of("other");
    assertThatThrownBy(() -> history.list(other, BOT)).isInstanceOf(BotNotFoundException.class);
    assertThatThrownBy(() -> history.restore(other, BOT, "v")).isInstanceOf(BotNotFoundException.class);
    verifyNoInteractions(versions);
    assertThatThrownBy(() -> history.restore(OWNER, BOT, "foreign"))
        .isInstanceOf(AssistantNotFoundException.class);
    verify(versions).find(BOT, "foreign");
    verify(bots, never()).save(any());
  }

  @Test
  void fixedInstructionsRefuseRestore() {
    var history = history("HR");
    assertThat(history.list(OWNER, BOT).locked()).isTrue();
    assertThatThrownBy(() -> history.restore(OWNER, BOT, "v")).isInstanceOfSatisfying(
        AssistantConflictException.class, ex -> assertThat(ex.code()).isEqualTo("instructions_locked"));
    verify(bots, never()).save(any());
  }
}
