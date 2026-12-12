package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.catalog.BotCatalogProducts;
import com.expressai.application.catalog.CatalogProductCache;
import com.expressai.application.port.in.ConfigureBatchPreorderUseCase.Command;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.BotOwnershipException;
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

class ConfigureBatchPreorderServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-02T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private BotAssetRepository botAssets;
  private MetaCatalogGateway metaCatalog;
  private ConfigureBatchPreorderService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    botAssets = mock(BotAssetRepository.class);
    metaCatalog = mock(MetaCatalogGateway.class);
    Clock clock = () -> NOW;
    BotCatalogProducts catalogProducts =
        new BotCatalogProducts(botAssets, new CatalogProductCache(metaCatalog, clock));
    when(bots.save(any())).thenAnswer(i -> i.getArgument(0));
    service = new ConfigureBatchPreorderService(bots, catalogProducts, clock);
  }

  private Bot ownedBot() {
    return Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW.minusSeconds(3600));
  }

  private BotAsset catalogAsset() {
    return BotAsset.createCatalog(
        BotAssetId.of("ba_1"), BOT_ID, OWNER, "Menú",
        new CatalogAssetData(MetaCatalogId.of("cat-1"), "biz", CatalogOrigin.CREATED, null), NOW);
  }

  @Test
  void enablesBatchPreorderWithMinimum() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));

    Bot result = service.configure(new Command(OWNER, BOT_ID, true, 8));

    assertThat(result.batchPreorderEnabled()).isTrue();
    assertThat(result.batchMinRations()).isEqualTo(8);
  }

  @Test
  void rejectsWhenRequesterDoesNotOwnBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));

    assertThatThrownBy(() -> service.configure(new Command(UserId.of("intruder"), BOT_ID, true, 10)))
        .isInstanceOf(BotOwnershipException.class);
  }

  @Test
  void rejectsUnknownBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.configure(new Command(OWNER, BOT_ID, true, 10)))
        .isInstanceOf(BotNotFoundException.class);
  }

  @Test
  void rejectsEnablingWhenCatalogProductsExist() {
    // Ordering-mode guard: à-la-carte catalog products and batch pre-order are mutually exclusive.
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(botAssets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalogAsset()));
    when(metaCatalog.listProducts("cat-1")).thenReturn(List.of(
        new CatalogProduct("m1", "sku-1", "Feijoada Leve", null, "EUR", 1150L, null, true, null, null)));

    assertThatThrownBy(() -> service.configure(new Command(OWNER, BOT_ID, true, 10)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("à-la-carte");
  }

  @Test
  void allowsDisablingBatch() {
    // Disabling batch skips the guard entirely (only enabling can conflict with à-la-carte).
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));

    Bot result = service.configure(new Command(OWNER, BOT_ID, false, null));

    assertThat(result.batchPreorderEnabled()).isFalse();
  }

  @Test
  void refusesEnablingWhenMetaCannotBeReached() {
    // The guard must not fail open: a Meta outage must surface as an error, not be treated as
    // "no products, safe to enable".
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(botAssets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalogAsset()));
    when(metaCatalog.listProducts("cat-1")).thenThrow(new MetaCatalogException("down", null));

    assertThatThrownBy(() -> service.configure(new Command(OWNER, BOT_ID, true, 10)))
        .isInstanceOf(MetaCatalogException.class);
    verify(bots, never()).save(any());
  }

  @Test
  void disablingNeverCallsMeta() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot()));
    when(botAssets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalogAsset()));
    when(metaCatalog.listProducts("cat-1")).thenThrow(new MetaCatalogException("down", null));

    Bot result = service.configure(new Command(OWNER, BOT_ID, false, null));

    assertThat(result.batchPreorderEnabled()).isFalse();
    verify(metaCatalog, never()).listProducts(any());
  }
}
