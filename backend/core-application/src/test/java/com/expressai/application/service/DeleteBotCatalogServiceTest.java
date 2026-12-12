package com.expressai.application.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.DeleteBotCatalogUseCase.Command;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.CatalogItemRepository;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.entity.CatalogItem;
import com.expressai.domain.enums.CatalogItemType;
import com.expressai.domain.enums.CatalogOrigin;
import com.expressai.domain.exception.MetaCatalogException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.CatalogItemId;
import com.expressai.domain.id.MetaCatalogId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CatalogAssetData;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DeleteBotCatalogServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-03T10:00:00Z");
  private static final UserId OWNER = UserId.of("u_1");
  private static final BotId BOT_ID = BotId.of("b_1");

  @Mock BotRepository bots;
  @Mock BotAssetRepository assets;
  @Mock CatalogItemRepository items;
  @Mock ObjectStorageGateway storage;
  @Mock MetaCatalogGateway gateway;
  @InjectMocks DeleteBotCatalogService service;

  @Test
  void disconnectsBestEffortDeletesImagesAndTheRowButNeverTheMetaCatalog() {
    Bot bot = Bot.create(BOT_ID, OWNER, "C", "F", NOW);
    bot.setWhatsappBusinessAccountId("waba-1", NOW);
    BotAsset catalog = BotAsset.createCatalog(BotAssetId.of("ba_1"), BOT_ID, OWNER, "Menú",
        new CatalogAssetData(MetaCatalogId.of("cat-1"), "biz", CatalogOrigin.ATTACHED, NOW), NOW);
    CatalogItem image = CatalogItem.create(CatalogItemId.of("ci_1"), BotAssetId.of("ba_1"), OWNER,
        CatalogItemType.IMAGE, "u_1/ci_1.png", "https://cdn/ci_1.png", "image/png", 10, "a.png", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(assets.findCatalogByBotId(BOT_ID)).thenReturn(Optional.of(catalog));
    when(items.findByBotAssetId(BotAssetId.of("ba_1"))).thenReturn(List.of(image));
    doThrow(new MetaCatalogException("flaky", null)).when(gateway).disconnectFromWaba("waba-1", "cat-1");

    service.delete(new Command(OWNER, BOT_ID));

    verify(storage).delete("u_1/ci_1.png");
    verify(items).delete(CatalogItemId.of("ci_1"));
    verify(assets).delete(BotAssetId.of("ba_1"));
    verify(gateway, org.mockito.Mockito.never()).deleteProduct(any());
  }
}
