package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.CheckCatalogWabaConnectionUseCase;
import com.expressai.application.port.in.CheckCatalogWabaConnectionUseCase.Command;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.exception.CatalogNotAttachedException;
import com.expressai.domain.exception.MetaCatalogException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CatalogAssetData;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CheckCatalogWabaConnectionServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-03T10:00:00Z");
  private static final UserId OWNER = UserId.of("u_1");
  private static final BotId BOT_ID = BotId.of("b_1");

  @Mock BotRepository bots;
  @Mock BotAssetRepository assets;
  @Mock MetaCatalogGateway gateway;
  @Mock Clock clock;

  private CheckCatalogWabaConnectionUseCase service;

  @BeforeEach
  void setUp() {
    service = new CheckCatalogWabaConnectionService(bots, assets, gateway, clock);
  }

  private Bot bot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "C", "F", NOW.minusSeconds(60));
    bot.setWhatsappBusinessAccountId("waba-1", NOW.minusSeconds(60));
    return bot;
  }

  private BotAsset catalog(Instant connectedAt) {
    return BotAsset.createCatalog(BotAssetId.of("ba_1"), BOT_ID, OWNER, "Menú",
        new CatalogAssetData(MetaCatalogId.of("cat-1"), "biz", CatalogOrigin.ATTACHED, connectedAt), NOW);
  }

  @Test
  void stampsWhenMetaListsTheCatalogOnTheWaba() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalog(null)));
    when(gateway.listWabaCatalogIds("waba-1")).thenReturn(List.of("cat-0", "cat-1"));
    when(clock.now()).thenReturn(NOW);
    when(assets.save(any(BotAsset.class))).thenAnswer(inv -> inv.getArgument(0));

    BotAsset saved = service.check(new Command(OWNER, BOT_ID));

    assertThat(saved.catalogData().orElseThrow().wabaConnectedAt()).isEqualTo(NOW);
  }

  @Test
  void clearsAStaleStampWhenMetaNoLongerListsIt() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalog(NOW.minusSeconds(3600))));
    when(gateway.listWabaCatalogIds("waba-1")).thenReturn(List.of("cat-0"));
    when(clock.now()).thenReturn(NOW);
    when(assets.save(any(BotAsset.class))).thenAnswer(inv -> inv.getArgument(0));

    BotAsset saved = service.check(new Command(OWNER, BOT_ID));

    assertThat(saved.catalogData().orElseThrow().wabaConnected()).isFalse();
    verify(assets).save(any(BotAsset.class));
  }

  @Test
  void metaReadFailurePropagatesAndPersistsNothing() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalog(null)));
    when(gateway.listWabaCatalogIds("waba-1")).thenThrow(new MetaCatalogException("(#10) SMB", "10"));

    assertThatThrownBy(() -> service.check(new Command(OWNER, BOT_ID))).isInstanceOf(MetaCatalogException.class);
    verify(assets, org.mockito.Mockito.never()).save(any());
  }

  @Test
  void refusesWithoutWabaOrCatalog() {
    Bot noWaba = Bot.create(BOT_ID, OWNER, "C", "F", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(noWaba));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalog(null)));
    assertThatThrownBy(() -> service.check(new Command(OWNER, BOT_ID))).isInstanceOf(IllegalStateException.class);

    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.check(new Command(OWNER, BOT_ID))).isInstanceOf(CatalogNotAttachedException.class);
  }
}
