package com.expressai.application.service;

import com.expressai.application.port.in.DeleteBotCatalogUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.CatalogItemRepository;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.entity.CatalogItem;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Removes the CATALOG-type asset owned by a bot. No-op if the bot has no catalog. Detach never
 * deletes anything in Meta: it disconnects the catalog from the bot's WhatsApp Business Account
 * best-effort (the Meta catalog itself may be attached to other surfaces in Commerce Manager, or
 * simply outlive this bot), deletes the hosted product images and their rows, then the asset row
 * itself.
 */
@Service
public final class DeleteBotCatalogService implements DeleteBotCatalogUseCase {

  private static final System.Logger log = System.getLogger(DeleteBotCatalogService.class.getName());

  private final BotRepository bots;
  private final BotAssetRepository assets;
  private final CatalogItemRepository items;
  private final ObjectStorageGateway storage;
  private final MetaCatalogGateway gateway;

  public DeleteBotCatalogService(BotRepository bots, BotAssetRepository assets, CatalogItemRepository items,
      ObjectStorageGateway storage, MetaCatalogGateway gateway) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.assets = Objects.requireNonNull(assets, "assets");
    this.items = Objects.requireNonNull(items, "items");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.gateway = Objects.requireNonNull(gateway, "gateway");
  }

  @Override
  public void delete(Command command) {
    Bot bot = bots.findById(command.botId()).orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requestingUser());
    Optional<BotAsset> catalogOpt = assets.findCatalogByBotId(bot.id());
    if (catalogOpt.isEmpty()) return;
    BotAsset catalog = catalogOpt.get();
    String catalogId = catalog.catalogData().orElseThrow().metaCatalogId().value();
    // Best-effort: the row goes regardless. The Meta catalog itself is never deleted — it is the
    // owner's, and may be attached to other surfaces in Commerce Manager.
    bot.whatsappBusinessAccountId().ifPresent(waba -> {
      try {
        gateway.disconnectFromWaba(waba, catalogId);
      } catch (RuntimeException ex) {
        log.log(System.Logger.Level.WARNING, () -> "[catalog] WABA disconnect failed for bot "
            + bot.id().value() + ": " + ex.getMessage());
      }
    });
    for (CatalogItem image : items.findByBotAssetId(catalog.id())) {
      try { storage.delete(image.storageKey()); } catch (RuntimeException ignored) { /* orphan object, harmless */ }
      items.delete(image.id());
    }
    assets.delete(catalog.id());
  }
}
