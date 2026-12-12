package com.expressai.application.service;

import com.expressai.application.port.in.ListBotDocumentsUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ListBotDocumentsService implements ListBotDocumentsUseCase {

  private final BotRepository bots;
  private final BotAssetRepository assets;

  public ListBotDocumentsService(BotRepository bots, BotAssetRepository assets) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.assets = Objects.requireNonNull(assets, "assets");
  }

  @Override
  public List<BotAsset> list(Query query) {
    Bot bot =
        bots.findById(query.botId())
            .orElseThrow(() -> new BotNotFoundException(query.botId()));
    bot.assertOwnedBy(query.requestingUser());
    return assets.findDocumentsByBotId(query.botId());
  }
}
