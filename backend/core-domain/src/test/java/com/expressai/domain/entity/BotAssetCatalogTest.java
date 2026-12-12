package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CatalogAssetData;
import com.expressai.domain.valuetype.DocumentAssetData;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BotAssetCatalogTest {

  private static final Instant T0 = Instant.parse("2026-09-03T10:00:00Z");

  @Test
  void markCatalogWabaConnectedStampsTheTime() {
    BotAsset asset = BotAsset.createCatalog(BotAssetId.of("ba1"), BotId.of("b1"), UserId.of("u1"),
        "Menu", new CatalogAssetData(MetaCatalogId.of("c1"), "biz", CatalogOrigin.ATTACHED, null), T0);
    assertThat(asset.catalogData().orElseThrow().wabaConnected()).isFalse();

    asset.markCatalogWabaConnected(T0.plusSeconds(5));

    CatalogAssetData data = asset.catalogData().orElseThrow();
    assertThat(data.wabaConnected()).isTrue();
    assertThat(data.wabaConnectedAt()).isEqualTo(T0.plusSeconds(5));
    assertThat(data.origin()).isEqualTo(CatalogOrigin.ATTACHED);
    assertThat(asset.updatedAt()).isEqualTo(T0.plusSeconds(5));
  }

  @Test
  void markCatalogWabaConnectedRefusesNonCatalogAssets() {
    BotAsset doc = BotAsset.createDocument(BotAssetId.of("ba2"), BotId.of("b1"), UserId.of("u1"),
        "doc.pdf", new DocumentAssetData("k", "https://x/y.pdf", "application/pdf", 10, "doc.pdf", ""), T0);
    assertThatThrownBy(() -> doc.markCatalogWabaConnected(T0)).isInstanceOf(IllegalStateException.class);
  }
}
