package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.id.MetaCatalogId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CatalogAssetDataTest {

  private static final MetaCatalogId META_CATALOG = MetaCatalogId.of("123456789");

  @Test
  void exposesAllFields() {
    CatalogAssetData data = new CatalogAssetData(META_CATALOG, "biz_1", CatalogOrigin.CREATED, null);

    assertThat(data.metaCatalogId()).isEqualTo(META_CATALOG);
    assertThat(data.businessId()).isEqualTo("biz_1");
    assertThat(data.origin()).isEqualTo(CatalogOrigin.CREATED);
    assertThat(data.wabaConnectedAt()).isNull();
  }

  @Test
  void rejectsNullMetaCatalogId() {
    assertThatThrownBy(() -> new CatalogAssetData(null, "biz_1", CatalogOrigin.CREATED, null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void rejectsNullOrigin() {
    assertThatThrownBy(() -> new CatalogAssetData(META_CATALOG, "biz_1", null, null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void rejectsBlankBusinessId() {
    assertThatThrownBy(() -> new CatalogAssetData(META_CATALOG, " ", CatalogOrigin.CREATED, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("businessId");
  }

  @Test
  void implementsBotAssetData() {
    BotAssetData data = new CatalogAssetData(META_CATALOG, "biz_1", CatalogOrigin.CREATED, null);
    assertThat(data).isInstanceOf(CatalogAssetData.class);
  }

  @Test
  void wabaConnectedReflectsWabaConnectedAt() {
    CatalogAssetData data = new CatalogAssetData(META_CATALOG, "biz_1", CatalogOrigin.CREATED, null);
    assertThat(data.wabaConnected()).isFalse();

    Instant at = Instant.parse("2026-09-03T10:00:00Z");
    CatalogAssetData connected = data.withWabaConnectedAt(at);
    assertThat(connected.wabaConnected()).isTrue();
    assertThat(connected.wabaConnectedAt()).isEqualTo(at);
    assertThat(connected.metaCatalogId()).isEqualTo(META_CATALOG);
    assertThat(connected.businessId()).isEqualTo("biz_1");
    assertThat(connected.origin()).isEqualTo(CatalogOrigin.CREATED);
  }
}
