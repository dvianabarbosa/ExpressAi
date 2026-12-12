package com.expressai.web.bot;

import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.valuetype.DocumentAssetData;
import java.time.Instant;

public final class BotDocumentDtos {

  private BotDocumentDtos() {}

  /**
   * Wire-shape for a knowledge document. Built from a DOCUMENT-type {@link BotAsset}; the
   * payload data lives in {@link DocumentAssetData}. Field names are kept stable for the legacy
   * {@code /api/bots/{id}/documents} routes the frontend still uses.
   */
  public record BotDocumentResponse(
      String id,
      String botId,
      String storageKey,
      String publicUrl,
      String contentType,
      long sizeBytes,
      String originalFilename,
      Instant createdAt) {

    public static BotDocumentResponse from(BotAsset asset) {
      DocumentAssetData data = asset.documentData().orElseThrow();
      return new BotDocumentResponse(
          asset.id().value(),
          asset.botId().value(),
          data.storageKey(),
          data.publicUrl(),
          data.contentType(),
          data.sizeBytes(),
          data.originalFilename(),
          asset.createdAt());
    }
  }
}
