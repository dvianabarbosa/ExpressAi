package com.expressai.application.catalog;

import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.domain.id.BotId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Bot → catalog id → products, for readers that only know the bot. */
@Component
public class BotCatalogProducts {

  private final BotAssetRepository assets;
  private final CatalogProductCache cache;

  public BotCatalogProducts(BotAssetRepository assets, CatalogProductCache cache) {
    this.assets = Objects.requireNonNull(assets);
    this.cache = Objects.requireNonNull(cache);
  }

  public Optional<String> catalogIdOf(BotId botId) {
    return assets.findCatalogByBotId(botId)
        .flatMap(a -> a.catalogData().map(d -> d.metaCatalogId().value()));
  }

  public List<CatalogProduct> productsFor(BotId botId) {
    return catalogIdOf(botId).map(cache::products).orElse(List.of());
  }

  /** For guards that must not fail open: a Meta failure propagates so the caller refuses instead
   *  of guessing. Unlike {@link #productsFor}, this always calls through to Meta (bypassing the
   *  cache's swallow-and-return-empty behaviour on a failed fetch) — a bot with no catalog still
   *  returns an empty list, since there is nothing to fetch. */
  public List<CatalogProduct> productsForStrict(BotId botId) {
    Optional<String> catalogId = catalogIdOf(botId);
    if (catalogId.isEmpty()) return List.of();
    return cache.refresh(catalogId.get());
  }

  public Map<String, CatalogProduct> byRetailerId(BotId botId, Collection<String> retailerIds) {
    return catalogIdOf(botId).map(id -> cache.byRetailerId(id, retailerIds)).orElse(Map.of());
  }

  public void invalidate(BotId botId) {
    catalogIdOf(botId).ifPresent(cache::invalidate);
  }
}
