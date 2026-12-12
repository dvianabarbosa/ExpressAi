package com.expressai.domain.valuetype;

import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.id.MetaCatalogId;
import java.time.Instant;
import java.util.Objects;

/** Payload of a CATALOG-type bot asset: the Meta Graph coordinates of one product catalog plus
 *  whether we have connected it to the bot's WhatsApp Business Account. Products are never stored
 *  here — Meta is the source of truth. */
public record CatalogAssetData(
    MetaCatalogId metaCatalogId, String businessId, CatalogOrigin origin, Instant wabaConnectedAt)
    implements BotAssetData {

  public CatalogAssetData {
    Objects.requireNonNull(metaCatalogId, "metaCatalogId");
    Objects.requireNonNull(origin, "origin");
    if (businessId == null || businessId.isBlank()) {
      throw new IllegalArgumentException("businessId must not be blank");
    }
  }

  public boolean wabaConnected() { return wabaConnectedAt != null; }

  public CatalogAssetData withWabaConnectedAt(Instant at) {
    return new CatalogAssetData(metaCatalogId, businessId, origin, at);
  }
}
