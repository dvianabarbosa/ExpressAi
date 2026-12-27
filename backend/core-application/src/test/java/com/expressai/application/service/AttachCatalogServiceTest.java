package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

import com.expressai.application.port.in.AttachCatalogUseCase;
import com.expressai.application.port.in.AttachCatalogUseCase.Command;
import com.expressai.application.port.in.AttachCatalogUseCase.Mode;
import com.expressai.application.port.in.AttachCatalogUseCase.Result;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogInfo;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.exception.MetaCatalogException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MetaCatalogId;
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
class AttachCatalogServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-03T10:00:00Z");
  private static final UserId OWNER = UserId.of("u_1");
  private static final BotId BOT_ID = BotId.of("b_1");

  @Mock BotRepository bots;
  @Mock BotAssetRepository assets;
  @Mock MetaCatalogGateway gateway;
  @Mock IdGenerator ids;
  @Mock Clock clock;

  private AttachCatalogUseCase service;

  @BeforeEach
  void setUp() {
    service = new AttachCatalogService(bots, assets, gateway, ids, clock);
    lenient().when(clock.now()).thenReturn(NOW);
  }

  private Bot bot(boolean withWaba) {
    Bot bot = Bot.create(BOT_ID, OWNER, "Concierge", "Friendly", NOW.minusSeconds(60));
    if (withWaba) bot.setWhatsappBusinessAccountId("waba-1", NOW.minusSeconds(60));
    return bot;
  }

  @Test
  void createModeCreatesInMetaReadsWabaConnectionAndPersists() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(true)));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());
    when(ids.newId()).thenReturn("ba_1");
    when(gateway.createCatalog("biz-42", "Menú")).thenReturn(MetaCatalogId.of("cat-1"));
    when(gateway.listWabaCatalogIds("waba-1")).thenReturn(List.of("cat-1"));
    when(assets.save(any(BotAsset.class))).thenAnswer(inv -> inv.getArgument(0));

    Result result = service.attach(new Command(OWNER, BOT_ID, Mode.CREATE, "biz-42", "Menú", null));

    assertThat(result.connectError()).isNull();
    var data = result.asset().catalogData().orElseThrow();
    assertThat(data.origin()).isEqualTo(CatalogOrigin.CREATED);
    assertThat(data.wabaConnectedAt()).isEqualTo(NOW);
    assertThat(result.asset().name()).isEqualTo("Menú");
  }

  @Test
  void attachModeReadsNameAndBusinessFromMeta() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(true)));
    when(gateway.listWabaCatalogIds("waba-1")).thenReturn(List.of("cat-1", "cat-9"));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());
    when(ids.newId()).thenReturn("ba_1");
    when(gateway.getCatalog("cat-9")).thenReturn(new CatalogInfo("cat-9", "Carta", "biz-7"));
    when(assets.save(any(BotAsset.class))).thenAnswer(inv -> inv.getArgument(0));

    Result result = service.attach(new Command(OWNER, BOT_ID, Mode.ATTACH, null, null, "cat-9"));

    var data = result.asset().catalogData().orElseThrow();
    assertThat(data.origin()).isEqualTo(CatalogOrigin.ATTACHED);
    assertThat(data.businessId()).isEqualTo("biz-7");
    assertThat(data.wabaConnected()).isTrue();
    assertThat(result.asset().name()).isEqualTo("Carta");
  }

  @Test
  void attachModeFallsBackWhenMetaOmitsTheBusiness() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(true)));
    when(gateway.listWabaCatalogIds("waba-1")).thenReturn(List.of("cat-1", "cat-9"));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());
    when(ids.newId()).thenReturn("ba_1");
    when(gateway.getCatalog("cat-9")).thenReturn(new CatalogInfo("cat-9", "Carta", ""));
    when(assets.save(any(BotAsset.class))).thenAnswer(inv -> inv.getArgument(0));

    Result result = service.attach(new Command(OWNER, BOT_ID, Mode.ATTACH, null, null, "cat-9"));

    var data = result.asset().catalogData().orElseThrow();
    assertThat(data.businessId()).isEqualTo("unknown");
  }

  @Test
  void wabaReadFailureStillPersistsAndReportsTheError() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(true)));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());
    when(ids.newId()).thenReturn("ba_1");
    when(gateway.createCatalog("biz-42", "Menú")).thenReturn(MetaCatalogId.of("cat-1"));
    when(gateway.listWabaCatalogIds("waba-1")).thenThrow(new MetaCatalogException("(#200) no permission", "200"));
    when(assets.save(any(BotAsset.class))).thenAnswer(inv -> inv.getArgument(0));

    Result result = service.attach(new Command(OWNER, BOT_ID, Mode.CREATE, "biz-42", "Menú", null));

    assertThat(result.connectError()).isEqualTo("(#200) no permission");
    assertThat(result.asset().catalogData().orElseThrow().wabaConnected()).isFalse();
    verify(assets).save(any(BotAsset.class));
  }

  @Test
  void metaFailurePersistsNothing() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(true)));
    when(gateway.listWabaCatalogIds("waba-1")).thenReturn(List.of("cat-1", "cat-9"));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());
    when(gateway.getCatalog("cat-9")).thenThrow(new MetaCatalogException("Unsupported get request", "100"));

    assertThatThrownBy(() -> service.attach(new Command(OWNER, BOT_ID, Mode.ATTACH, null, null, "cat-9")))
        .isInstanceOf(MetaCatalogException.class);
    verify(assets, never()).save(any());
  }

  @Test
  void secondCatalogIsRefused() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(false)));
    BotAsset existing = BotAsset.createCatalog(com.expressai.domain.id.BotAssetId.of("ba_0"), BOT_ID, OWNER, "Old",
        new com.expressai.domain.valuetype.CatalogAssetData(MetaCatalogId.of("cat-0"), "biz", CatalogOrigin.CREATED, null), NOW);
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(existing));

    assertThatThrownBy(() -> service.attach(new Command(OWNER, BOT_ID, Mode.CREATE, "biz", "X", null)))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void commandValidatesModeSpecificFields() {
    assertThatThrownBy(() -> new Command(OWNER, BOT_ID, Mode.CREATE, " ", "X", null)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Command(OWNER, BOT_ID, Mode.ATTACH, null, null, "")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void refusesACatalogThatIsNotLinkedToTheBotsOwnWhatsappAccount() {
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());
    when(gateway.listWabaCatalogIds("waba-1")).thenReturn(List.of("cat-1"));
    for (boolean withWaba : List.of(true, false)) {
      when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(withWaba)));
      assertThatThrownBy(() -> service.attach(new Command(OWNER, BOT_ID, Mode.ATTACH, null, null, "cat-9")))
          .isInstanceOf(IllegalArgumentException.class);
    }
    // Not even its name is read.
    verify(gateway, never()).getCatalog(any());
    verify(assets, never()).save(any());
  }

  @Test
  void anUnreadableLinkListAttachesNothing() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(true)));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());
    when(gateway.listWabaCatalogIds("waba-1")).thenThrow(new MetaCatalogException("(#200) no permission", "200"));
    assertThatThrownBy(() -> service.attach(new Command(OWNER, BOT_ID, Mode.ATTACH, null, null, "cat-9")))
        .isInstanceOf(MetaCatalogException.class);
    verify(assets, never()).save(any());
  }
}
