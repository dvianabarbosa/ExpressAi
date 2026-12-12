package com.expressai.application.service;

import com.expressai.application.catalog.CatalogProductCache;
import com.expressai.application.catalog.RetailerIds;
import com.expressai.application.port.in.CatalogProductsUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.MetaCatalogGateway.ProductSpec;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CatalogNotAttachedException;
import com.expressai.domain.exception.CatalogProductNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class CatalogProductsService implements CatalogProductsUseCase {

  /** Meta requires a product {@code url}; the owner never sees it. */
  static final String FALLBACK_LINK = "https://www.expressai.bot";

  private final BotRepository bots;
  private final BotAssetRepository assets;
  private final MetaCatalogGateway gateway;
  private final CatalogProductCache cache;
  private final IdGenerator ids;

  public CatalogProductsService(BotRepository bots, BotAssetRepository assets, MetaCatalogGateway gateway,
      CatalogProductCache cache, IdGenerator ids) {
    this.bots = Objects.requireNonNull(bots);
    this.assets = Objects.requireNonNull(assets);
    this.gateway = Objects.requireNonNull(gateway);
    this.cache = Objects.requireNonNull(cache);
    this.ids = Objects.requireNonNull(ids);
  }

  @Override
  public List<CatalogProduct> list(Query query) {
    return cache.refresh(catalogIdOf(query.requestingUser(), query.botId()).catalogId());
  }

  @Override
  public CatalogProduct create(CreateCommand c) {
    Attached attached = catalogIdOf(c.requestingUser(), c.botId());
    String retailerId = RetailerIds.generate(c.name(), suffix());
    boolean available = c.available() && !(c.inventory() != null && c.inventory() == 0);
    ProductSpec spec = new ProductSpec(retailerId, c.name().trim(), c.description(), c.amountMinor(), c.currency(),
        available, c.inventory(), c.imageUrl(), linkFor(attached.bot()), c.category());
    String metaId = gateway.createProduct(attached.catalogId(), spec);
    cache.invalidate(attached.catalogId());
    return new CatalogProduct(metaId, retailerId, spec.name(), spec.description(), spec.currency(), c.amountMinor(),
        spec.imageUrl(), available, c.inventory(), c.category());
  }

  @Override
  public CatalogProduct update(UpdateCommand c) {
    Attached attached = catalogIdOf(c.requestingUser(), c.botId());
    CatalogProduct current = resolve(attached.catalogId(), c.retailerId());
    Integer inventory = c.inventory() != null ? c.inventory() : current.inventory();
    Boolean available = c.available();
    if (c.inventory() != null && c.inventory() == 0) available = false;
    ProductSpec spec = new ProductSpec(null, c.name(), c.description(), c.amountMinor(), c.currency(), available,
        c.inventory(), c.imageUrl(), null, c.category());
    gateway.updateProduct(current.metaProductId(), spec);
    cache.invalidate(attached.catalogId());
    return new CatalogProduct(current.metaProductId(), current.retailerId(),
        c.name() != null ? c.name().trim() : current.name(),
        c.description() != null ? c.description() : current.description(),
        c.currency() != null ? c.currency() : current.currency(),
        c.amountMinor() != null ? c.amountMinor() : current.amountMinor(),
        c.imageUrl() != null ? c.imageUrl() : current.imageUrl(),
        available != null ? available : current.available(),
        inventory,
        c.category() != null ? c.category() : current.category());
  }

  @Override
  public void delete(DeleteCommand c) {
    Attached attached = catalogIdOf(c.requestingUser(), c.botId());
    CatalogProduct current = resolve(attached.catalogId(), c.retailerId());
    gateway.deleteProduct(current.metaProductId());
    cache.invalidate(attached.catalogId());
  }

  private CatalogProduct resolve(String catalogId, String retailerId) {
    CatalogProduct p = cache.byRetailerId(catalogId, List.of(retailerId)).get(retailerId);
    if (p == null) throw new CatalogProductNotFoundException(retailerId);
    return p;
  }

  private Attached catalogIdOf(UserId user, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(user);
    BotAsset catalog = assets.findCatalogByBotId(botId).orElseThrow(() -> new CatalogNotAttachedException(botId));
    return new Attached(bot, catalog.catalogData().orElseThrow().metaCatalogId().value());
  }

  private static String linkFor(Bot bot) {
    String website = bot.businessProfile().website();
    return website == null || website.isBlank() ? FALLBACK_LINK : website;
  }

  /** 4 base36 chars from the id generator: enough to make same-name products distinct. */
  private String suffix() {
    String cleaned = ids.newId().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    while (cleaned.length() < 4) cleaned = cleaned + "0";
    return cleaned.substring(0, 4);
  }

  private record Attached(Bot bot, String catalogId) {}
}
