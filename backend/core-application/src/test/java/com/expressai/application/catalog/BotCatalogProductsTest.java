package com.expressai.application.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.CatalogOrigin;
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

class BotCatalogProductsTest {

  private static final Instant NOW = Instant.parse("2026-09-03T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotAssetRepository botAssets;
  private MetaCatalogGateway metaCatalog;
  private BotCatalogProducts catalogProducts;

  @BeforeEach
  void setUp() {
    botAssets = mock(BotAssetRepository.class);
    metaCatalog = mock(MetaCatalogGateway.class);
    Clock clock = () -> NOW;
    catalogProducts = new BotCatalogProducts(botAssets, new CatalogProductCache(metaCatalog, clock));
  }

  private BotAsset catalogAsset() {
    return BotAsset.createCatalog(
        BotAssetId.of("ba_1"), BOT_ID, OWNER, "Menú",
        new CatalogAssetData(MetaCatalogId.of("cat-1"), "biz", CatalogOrigin.CREATED, null), NOW);
  }

  @Test
  void productsForStrictReturnsEmptyWhenTheBotHasNoCatalog() {
    when(botAssets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.empty());

    assertThat(catalogProducts.productsForStrict(BOT_ID)).isEmpty();
  }

  @Test
  void productsForStrictPropagatesMetaFailure() {
    when(botAssets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalogAsset()));
    when(metaCatalog.listProducts("cat-1")).thenThrow(new MetaCatalogException("down", null));

    assertThatThrownBy(() -> catalogProducts.productsForStrict(BOT_ID))
        .isInstanceOf(MetaCatalogException.class);
  }

  @Test
  void productsForStrictReturnsFreshProductsFromMeta() {
    when(botAssets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalogAsset()));
    when(metaCatalog.listProducts("cat-1")).thenReturn(List.of(
        new CatalogProduct("m1", "sku-1", "One", null, "EUR", 100L, null, true, null, null)));

    assertThat(catalogProducts.productsForStrict(BOT_ID)).extracting(CatalogProduct::retailerId)
        .containsExactly("sku-1");
  }
}
