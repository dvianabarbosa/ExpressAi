package com.expressai.application.port.out;

import com.expressai.domain.entity.CatalogItem;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.CatalogItemId;
import java.util.List;
import java.util.Optional;

/**
 * Persistence port for items (today: product images) held inside a CATALOG-type
 * {@link com.expressai.domain.entity.BotAsset}. Replaces the legacy
 * {@code CatalogAssetRepository}; items reference their parent via {@link BotAssetId}.
 */
public interface CatalogItemRepository {

  Optional<CatalogItem> findById(CatalogItemId id);

  /** Returns items belonging to the catalog asset, most-recent first. */
  List<CatalogItem> findByBotAssetId(BotAssetId botAssetId);

  CatalogItem save(CatalogItem item);

  void delete(CatalogItemId id);
}
