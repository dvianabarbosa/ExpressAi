package com.expressai.web.asset;

import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.enums.BotAssetType;
import com.expressai.domain.valuetype.CatalogAssetData;
import com.expressai.domain.valuetype.DocumentAssetData;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

public final class BotAssetDtos {

  private BotAssetDtos() {}

  public record AttachCatalogRequest(@NotBlank String mode, String businessId, String name, String catalogId) {}

  public record AttachCatalogResponse(BotAssetResponse asset, String connectError) {}

  /**
   * Polymorphic response for any per-bot asset. {@code type} discriminates which side payload
   * field is populated: CATALOG → {@code catalog} is set, DOCUMENT → {@code document} is set. Future asset types add a new sibling field.
   */
  public record BotAssetResponse(
      String id,
      String botId,
      BotAssetType type,
      String name,
      CatalogPayload catalog,
      DocumentPayload document,
      Instant createdAt,
      Instant updatedAt) {

    public static BotAssetResponse from(BotAsset asset) {
      return new BotAssetResponse(
          asset.id().value(),
          asset.botId().value(),
          asset.type(),
          asset.name(),
          asset.catalogData().map(CatalogPayload::from).orElse(null),
          asset.documentData().map(DocumentPayload::from).orElse(null),
          asset.createdAt(),
          asset.updatedAt());
    }
  }

  public record CatalogPayload(
      String metaCatalogId, String businessId, String origin, boolean wabaConnected,
      Instant wabaConnectedAt) {

    public static CatalogPayload from(CatalogAssetData data) {
      return new CatalogPayload(data.metaCatalogId().value(), data.businessId(),
          data.origin().name(), data.wabaConnected(), data.wabaConnectedAt());
    }
  }

  public record DocumentPayload(
      String storageKey,
      String publicUrl,
      String contentType,
      long sizeBytes,
      String originalFilename,
      boolean hasExtractedText) {

    public static DocumentPayload from(DocumentAssetData data) {
      return new DocumentPayload(
          data.storageKey(),
          data.publicUrl(),
          data.contentType(),
          data.sizeBytes(),
          data.originalFilename(),
          !data.extractedText().isBlank());
    }
  }
}
