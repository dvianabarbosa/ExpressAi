package com.expressai.application.port.out;

import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import java.util.List;
import java.util.Optional;

/**
 * Persistence port for per-bot assets (CATALOG, DOCUMENT, future REPORT). Unifies what used to
 * be three separate repositories ({@code CatalogRepository}, {@code BotDocumentRepository},
 * legacy product-image storage) behind a single contract keyed by {@link BotAssetId}.
 */
public interface BotAssetRepository {

  Optional<BotAsset> findById(BotAssetId id);

  /** Returns the bot's single CATALOG-type asset, if any. 1:1 by partial unique index. */
  Optional<BotAsset> findCatalogByBotId(BotId botId);

  /** Returns all DOCUMENT-type assets for a bot, oldest first (upload order). */
  List<BotAsset> findDocumentsByBotId(BotId botId);

  /** Returns every asset for the bot regardless of type, most-recent first. */
  List<BotAsset> findAllByBotId(BotId botId);

  /** PDF documents whose extracted text is empty — used by the one-time backfill that
   *  retroactively text-extracts oversized PDFs after the page-limit fix landed. */
  List<BotAsset> findPdfDocumentsWithoutExtractedText();

  BotAsset save(BotAsset asset);

  void delete(BotAssetId id);
}
