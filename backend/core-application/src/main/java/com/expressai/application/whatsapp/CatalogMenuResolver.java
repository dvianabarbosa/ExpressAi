package com.expressai.application.whatsapp;

import com.expressai.application.catalog.CatalogProductCache;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Builds the per-bot {@link CatalogMenu} by joining the bot's CATALOG asset (which knows the
 *  Meta catalog id) with the real products fetched from Meta through the shared
 *  {@link CatalogProductCache}. Returns {@link CatalogMenu#disabled()} when there is no catalog
 *  asset, the Meta call errors, or the catalog is empty. */
@Component
public class CatalogMenuResolver {

  private final BotAssetRepository assets;
  private final CatalogProductCache cache;

  public CatalogMenuResolver(BotAssetRepository assets, CatalogProductCache cache) {
    this.assets = Objects.requireNonNull(assets);
    this.cache = Objects.requireNonNull(cache);
  }

  public CatalogMenu forBot(Bot bot) {
    Optional<BotAsset> assetOpt = assets.findCatalogByBotId(bot.id());
    if (assetOpt.isEmpty()) return CatalogMenu.disabled();
    BotAsset asset = assetOpt.get();
    Optional<String> catalogIdOpt = asset.catalogData().map(d -> d.metaCatalogId().value());
    if (catalogIdOpt.isEmpty()) return CatalogMenu.disabled();
    String catalogId = catalogIdOpt.get();

    List<CatalogProduct> products = cache.products(catalogId);
    if (products.isEmpty()) return CatalogMenu.disabled();

    return CatalogMenu.fromProducts(catalogId, asset.name(), products, bot.language());
  }
}
