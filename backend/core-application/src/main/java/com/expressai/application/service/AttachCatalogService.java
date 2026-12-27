package com.expressai.application.service;

import com.expressai.application.port.in.AttachCatalogUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogInfo;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.valuetype.CatalogAssetData;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Gives a bot its one Meta catalog: creates a new empty one under the owner's Meta business, or
 * attaches an existing Commerce Manager catalog by id. Meta first, DB second: if Meta rejects the
 * create/lookup call, nothing is persisted. A bot may own at most one catalog asset (DB-level
 * partial unique index + service-level pre-check for a friendlier error).
 */
@Service
public final class AttachCatalogService implements AttachCatalogUseCase {

  private static final System.Logger log = System.getLogger(AttachCatalogService.class.getName());

  private final BotRepository bots;
  private final BotAssetRepository assets;
  private final MetaCatalogGateway gateway;
  private final IdGenerator ids;
  private final Clock clock;

  public AttachCatalogService(BotRepository bots, BotAssetRepository assets, MetaCatalogGateway gateway,
      IdGenerator ids, Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.assets = Objects.requireNonNull(assets);
    this.gateway = Objects.requireNonNull(gateway);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public Result attach(Command command) {
    Bot bot = bots.findById(command.botId()).orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requestingUser());
    assets.findCatalogByBotId(bot.id()).ifPresent(existing -> {
      throw new IllegalStateException("bot " + bot.id() + " already has a catalog asset (" + existing.id() + ")");
    });

    MetaCatalogId catalogId;
    String businessId;
    String name;
    CatalogOrigin origin;
    if (command.mode() == Mode.CREATE) {
      catalogId = gateway.createCatalog(command.businessId(), command.name());
      businessId = command.businessId();
      name = command.name();
      origin = CatalogOrigin.CREATED;
    } else {
      requireLinked(bot, command.catalogId());
      CatalogInfo info = gateway.getCatalog(command.catalogId());
      catalogId = MetaCatalogId.of(info.id());
      businessId = info.businessId() == null || info.businessId().isBlank() ? "unknown" : info.businessId();
      name = info.name() == null || info.name().isBlank() ? "Catalog " + info.id() : info.name();
      origin = CatalogOrigin.ATTACHED;
    }

    Instant now = clock.now();
    String connectError = null;
    Instant connectedAt = null;
    // Meta refuses POST /{waba}/product_catalogs for SMB-type businesses ("(#10) This operation
    // can not be performed on SMB business type", 2026-09-03), so the owner connects
    // the catalog in WhatsApp Manager and we only READ whether it is connected.
    if (bot.whatsappBusinessAccountId().isPresent()) {
      try {
        if (gateway.listWabaCatalogIds(bot.whatsappBusinessAccountId().get()).contains(catalogId.value())) {
          connectedAt = now;
        }
      } catch (RuntimeException ex) {
        log.log(System.Logger.Level.WARNING, () -> "[catalog] WABA connection read failed for bot "
            + bot.id().value() + ": " + ex.getMessage());
        connectError = ex.getMessage();
      }
    }

    BotAsset asset = BotAsset.createCatalog(BotAssetId.of(ids.newId()), bot.id(), bot.ownerId(), name,
        new CatalogAssetData(catalogId, businessId, origin, connectedAt), now);
    return new Result(assets.save(asset), connectError);
  }

  /** Our Meta token reaches every connected account's catalogs, and catalog ids are typed by hand.
   *  Only the business itself can link a catalog to its WhatsApp account, so the link is the proof. */
  private void requireLinked(Bot bot, String catalogId) {
    if (bot.whatsappBusinessAccountId()
        .filter(waba -> gateway.listWabaCatalogIds(waba).contains(catalogId)).isEmpty()) {
      throw new IllegalArgumentException(
          "Link the catalog to this assistant's WhatsApp account in WhatsApp Manager first.");
    }
  }
}
