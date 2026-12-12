package com.expressai.external.document;

import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.DocumentTextExtractor;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.valuetype.DocumentAssetData;
import java.util.List;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Self-heals PDF bot documents that were uploaded before the page-limit fix landed: any
 * DOCUMENT-type bot asset with empty {@code extracted_text} on its PDF payload gets its bytes
 * downloaded from S3, page-counted, and — if over Claude's 100-page native-document cap —
 * text-extracted via PDFBox and saved back through the asset.
 *
 * <p>Runs once at startup, in a background thread so it doesn't delay traffic. Idempotent: once
 * all rows are healed the query returns nothing and the runner is a no-op on future starts.
 *
 * <p>200 KB cap on saved text mirrors {@code UploadBotDocumentService.MAX_EXTRACTED_TEXT_CHARS}.
 */
@Component
public class BotDocumentBackfillRunner implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(BotDocumentBackfillRunner.class);
  private static final int CLAUDE_PDF_PAGE_LIMIT = 100;
  private static final int MAX_EXTRACTED_TEXT_CHARS = 200_000;

  private final BotAssetRepository assets;
  private final BotDocumentStorageGateway storage;
  private final DocumentTextExtractor extractor;
  private final Clock clock;

  public BotDocumentBackfillRunner(
      BotAssetRepository assets,
      BotDocumentStorageGateway storage,
      DocumentTextExtractor extractor,
      Clock clock) {
    this.assets = assets;
    this.storage = storage;
    this.extractor = extractor;
    this.clock = clock;
  }

  @Override
  public void run(ApplicationArguments args) {
    Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "bot-doc-backfill");
      t.setDaemon(true);
      return t;
    }).submit(this::runBackfill);
  }

  private void runBackfill() {
    try {
      List<BotAsset> candidates = assets.findPdfDocumentsWithoutExtractedText();
      if (candidates.isEmpty()) {
        log.info("[bot-doc backfill] nothing to do");
        return;
      }
      log.info("[bot-doc backfill] processing {} PDF row(s)", candidates.size());
      for (BotAsset asset : candidates) {
        processOne(asset);
      }
      log.info("[bot-doc backfill] done");
    } catch (RuntimeException ex) {
      log.warn("[bot-doc backfill] aborted with unexpected error", ex);
    }
  }

  private void processOne(BotAsset asset) {
    DocumentAssetData data = asset.documentData().orElseThrow();
    try {
      byte[] bytes = storage.download(data.storageKey());
      int pages = extractor.pageCount(bytes, data.contentType());
      if (pages <= CLAUDE_PDF_PAGE_LIMIT) {
        // Fits within Claude's native cap — leave as-is so it keeps riding as a document block.
        return;
      }
      String text = extractor.extract(bytes, data.contentType());
      String capped = capText(text);
      asset.replaceDocumentExtractedText(capped, clock.now());
      assets.save(asset);
      log.info(
          "[bot-doc backfill] extracted text for {} ({} pages, {} chars)",
          data.originalFilename(),
          pages,
          capped.length());
    } catch (RuntimeException ex) {
      log.warn(
          "[bot-doc backfill] failed for asset {} ({}): {}",
          asset.id().value(),
          data.originalFilename(),
          ex.getMessage());
    }
  }

  private static String capText(String text) {
    if (text == null) return "";
    if (text.length() <= MAX_EXTRACTED_TEXT_CHARS) return text;
    return text.substring(0, MAX_EXTRACTED_TEXT_CHARS)
        + "\n\n[truncated — document exceeded "
        + MAX_EXTRACTED_TEXT_CHARS
        + " characters]";
  }
}
