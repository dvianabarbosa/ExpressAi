package com.expressai.application.service.support;

import com.expressai.application.port.out.AiGateway.KnowledgeDocument;
import com.expressai.application.port.out.AiGateway.PdfKnowledge;
import com.expressai.application.port.out.AiGateway.TextKnowledge;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotKnowledgeEntryRepository;
import com.expressai.domain.entity.Bot;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Loads a bot's documents and shapes them for the LLM — extracted from the WhatsApp ingest
 *  service so every channel's ingest builds the same knowledge context.
 *
 *  <p>The presence of {@code extracted_text} is the discriminator (not the content type): any row
 *  with non-empty text rides as a {@code TextKnowledge} — covering both text-format uploads and
 *  oversized PDFs that the upload-time fallback (or the backfill runner) converted to text. Only
 *  PDFs whose text is empty fall through to {@code PdfKnowledge}; their bytes are downloaded from
 *  S3 and sent as native Claude document blocks. S3 download failures are skipped — one bad object
 *  should not block the reply. */
@Service
public class BotKnowledgeLoader {

  private final BotAssetRepository botAssets;
  private final BotDocumentStorageGateway botDocumentStorage;

  public BotKnowledgeLoader(
      BotAssetRepository botAssets, BotDocumentStorageGateway botDocumentStorage) {
    this.botAssets = Objects.requireNonNull(botAssets, "botAssets");
    this.botDocumentStorage = Objects.requireNonNull(botDocumentStorage, "botDocumentStorage");
  }

  private BotKnowledgeEntryRepository entries;

  /** Setter-injected so hand-built tests need no entry store. */
  @Autowired(required = false)
  public void setEntries(BotKnowledgeEntryRepository entries) {
    this.entries = entries;
  }

  /** The assistant's notes as one text, null when there are none. */
  public static String assistantNotes(BotKnowledgeEntryRepository entries, Bot bot) {
    if (entries == null) {
      return null;
    }
    String notes = entries.findByBot(bot.id()).stream()
        .map(e -> "## " + e.title() + "\n" + e.body())
        .collect(Collectors.joining("\n\n"));
    return notes.isEmpty() ? null : notes;
  }

  public List<KnowledgeDocument> loadKnowledgeDocs(Bot bot) {
    List<com.expressai.domain.entity.BotAsset> rows = botAssets.findDocumentsByBotId(bot.id());
    List<KnowledgeDocument> out = new ArrayList<>(rows.size() + 1);
    for (com.expressai.domain.entity.BotAsset row : rows) {
      com.expressai.domain.valuetype.DocumentAssetData data = row.documentData().orElseThrow();
      String text = data.extractedText();
      if (text != null && !text.isBlank()) {
        out.add(new TextKnowledge(data.originalFilename(), text));
        continue;
      }
      if ("application/pdf".equalsIgnoreCase(data.contentType())) {
        try {
          byte[] bytes = botDocumentStorage.download(data.storageKey());
          if (bytes != null && bytes.length > 0) {
            out.add(new PdfKnowledge(data.originalFilename(), bytes));
          }
        } catch (RuntimeException ignored) {
          // Skip this doc — the rest are still useful to the model.
        }
      }
    }
    // The website brief (V105) is one more reference document, named after the site so the
    // model can cite where a fact came from. Only a READY brief: PENDING/FAILED add nothing.
    bot.websiteKnowledge().readyBrief().ifPresent(brief ->
        out.add(new TextKnowledge("website: " + bot.businessProfile().website(), brief)));
    String notes = assistantNotes(entries, bot);
    if (notes != null) {
      out.add(new TextKnowledge("assistant notes", notes));
    }
    return out;
  }
}
