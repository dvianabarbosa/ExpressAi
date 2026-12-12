package com.expressai.application.service;

import com.expressai.application.port.in.CheckCatalogWabaConnectionUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CatalogNotAttachedException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class CheckCatalogWabaConnectionService implements CheckCatalogWabaConnectionUseCase {

  private final BotRepository bots;
  private final BotAssetRepository assets;
  private final MetaCatalogGateway gateway;
  private final Clock clock;

  public CheckCatalogWabaConnectionService(
      BotRepository bots, BotAssetRepository assets, MetaCatalogGateway gateway, Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.assets = Objects.requireNonNull(assets);
    this.gateway = Objects.requireNonNull(gateway);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public BotAsset check(Command command) {
    Bot bot = bots.findById(command.botId()).orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requestingUser());
    BotAsset catalog = assets.findCatalogByBotId(bot.id())
        .orElseThrow(() -> new CatalogNotAttachedException(bot.id()));
    String wabaId = bot.whatsappBusinessAccountId().orElseThrow(
        () -> new IllegalStateException("bot " + bot.id().value() + " has no WhatsApp Business Account linked"));
    String catalogId = catalog.catalogData().orElseThrow().metaCatalogId().value();
    // Reads are allowed for SMB businesses; the connection itself is made in WhatsApp Manager.
    if (gateway.listWabaCatalogIds(wabaId).contains(catalogId)) {
      catalog.markCatalogWabaConnected(clock.now());
    } else {
      catalog.clearCatalogWabaConnection(clock.now());
    }
    return assets.save(catalog);
  }
}
