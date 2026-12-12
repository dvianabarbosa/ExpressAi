package com.expressai.application.service;

import com.expressai.application.port.in.UploadBotDocumentUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotDocumentStorageGateway.StoredDocument;
import com.expressai.application.port.out.BotDocumentStorageGateway.StoredDocumentRequest;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.DocumentTextExtractor;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.valuetype.DocumentAssetData;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Uploads a knowledge document for a bot. Persists the bytes in the documents bucket and saves
 * a DOCUMENT-type {@link BotAsset}.
 *
 * <p>For text formats (.txt, .md, .csv) we extract once at upload time and stash the result in
 * the asset's payload — the gateway stitches that into the system prompt cheaply.
 *
 * <p>For PDFs we deliberately do NOT extract here: PDFs are sent to Claude as native
 * {@code document} content blocks at message time so structure, tables, and images survive.
 * {@code extracted_text} stays empty for PDFs.
 *
 * <p>Folder layout under the configured key prefix:
 * <ul>
 *   <li>If the bot has a WhatsApp number → {@code {phoneNumber}/{documentId}-{filename}}</li>
 *   <li>Otherwise → {@code bot/{botId}/{documentId}-{filename}}</li>
 * </ul>
 */
@Service
public final class UploadBotDocumentService implements UploadBotDocumentUseCase {

  /** 200 KB cap on extracted text per document so a few large text uploads cannot blow the LLM
   *  context window. Anything past this is truncated with a notice. PDFs under the page limit
   *  are not affected — they go through Claude's native document support. */
  private static final int MAX_EXTRACTED_TEXT_CHARS = 200_000;

  /** Claude's hard cap on pages per native PDF document block. PDFs over this fall back to
   *  text extraction at upload so the LLM still has the content (without image fidelity). */
  static final int CLAUDE_PDF_PAGE_LIMIT = 100;

  private static final String PDF_TYPE = "application/pdf";

  private static final Set<String> ALLOWED_CONTENT_TYPES =
      Set.of(
          "application/pdf",
          "text/plain",
          "text/markdown",
          "text/csv",
          "text/x-markdown");

  private final BotRepository bots;
  private final BotAssetRepository assets;
  private final BotDocumentStorageGateway storage;
  private final DocumentTextExtractor extractor;
  private final IdGenerator ids;
  private final Clock clock;

  public UploadBotDocumentService(
      BotRepository bots,
      BotAssetRepository assets,
      BotDocumentStorageGateway storage,
      DocumentTextExtractor extractor,
      IdGenerator ids,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.assets = Objects.requireNonNull(assets, "assets");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.extractor = Objects.requireNonNull(extractor, "extractor");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public BotAsset upload(Command command) {
    String normalizedContentType = normalizeContentType(command.contentType());
    if (!ALLOWED_CONTENT_TYPES.contains(normalizedContentType)) {
      throw new IllegalArgumentException(
          "Unsupported document content type: " + command.contentType());
    }

    Bot bot =
        bots.findById(command.botId())
            .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requestingUser());

    // PDFs ≤ 100 pages → native Claude document block (extractedText left empty).
    // PDFs > 100 pages → fall back to PDFBox text extraction so the content still reaches
    //   the LLM, just without layout/image fidelity. Anthropic caps native PDF blocks at
    //   100 pages per message; large legal/HR docs would otherwise be unusable.
    // Text formats are always extracted.
    String capped;
    if (PDF_TYPE.equals(normalizedContentType)) {
      int pages = extractor.pageCount(command.bytes(), normalizedContentType);
      if (pages > CLAUDE_PDF_PAGE_LIMIT) {
        capped = capText(extractor.extract(command.bytes(), normalizedContentType));
      } else {
        capped = "";
      }
    } else {
      capped = capText(extractor.extract(command.bytes(), normalizedContentType));
    }

    String documentId = ids.newId();
    String safeFilename = sanitizeFilename(command.originalFilename());
    String storageFilename = documentId + "-" + safeFilename;
    String folder = botFolder(bot);

    StoredDocument stored =
        storage.upload(
            new StoredDocumentRequest(
                command.bytes(), normalizedContentType, folder, storageFilename));

    DocumentAssetData data =
        new DocumentAssetData(
            stored.key(),
            stored.publicUrl(),
            normalizedContentType,
            command.bytes().length,
            command.originalFilename(),
            capped);
    BotAsset asset =
        BotAsset.createDocument(
            BotAssetId.of(documentId),
            bot.id(),
            bot.ownerId(),
            command.originalFilename(),
            data,
            clock.now());
    return assets.save(asset);
  }

  private static String normalizeContentType(String raw) {
    String normalized = raw.toLowerCase(Locale.ROOT).trim();
    int semi = normalized.indexOf(';');
    return semi >= 0 ? normalized.substring(0, semi).trim() : normalized;
  }

  private static String capText(String text) {
    if (text == null) return "";
    if (text.length() <= MAX_EXTRACTED_TEXT_CHARS) return text;
    return text.substring(0, MAX_EXTRACTED_TEXT_CHARS)
        + "\n\n[truncated — document exceeded "
        + MAX_EXTRACTED_TEXT_CHARS
        + " characters]";
  }

  private static String botFolder(Bot bot) {
    return bot.whatsappNumber()
        .filter(n -> !n.isBlank())
        .map(UploadBotDocumentService::sanitizeFolder)
        .orElseGet(() -> "bot/" + bot.id().value());
  }

  /** Strip path separators and whitespace from the WhatsApp number to keep the S3 key well-formed.
   *  E.164 numbers come in as {@code +5511...}; we keep the leading {@code +} since S3 accepts it
   *  in object keys. */
  private static String sanitizeFolder(String raw) {
    String cleaned = raw.trim().replaceAll("[\\s/]+", "");
    return cleaned.isEmpty() ? "unknown" : cleaned;
  }

  /** Drop directory components and collapse anything outside a conservative allowlist. The full
   *  original filename is still preserved verbatim on the row for display. */
  private static String sanitizeFilename(String raw) {
    String tail = raw;
    int slash = Math.max(raw.lastIndexOf('/'), raw.lastIndexOf('\\'));
    if (slash >= 0) {
      tail = raw.substring(slash + 1);
    }
    String cleaned = tail.replaceAll("[^A-Za-z0-9._-]+", "_");
    return cleaned.isEmpty() ? "document" : cleaned;
  }
}
