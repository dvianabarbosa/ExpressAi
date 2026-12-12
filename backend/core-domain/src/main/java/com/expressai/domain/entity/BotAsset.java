package com.expressai.domain.entity;

import com.expressai.domain.enums.BotAssetType;
import com.expressai.domain.exception.AssetOwnershipException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BotAssetData;
import com.expressai.domain.valuetype.CatalogAssetData;
import com.expressai.domain.valuetype.DocumentAssetData;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Per-bot asset. Today's variants are CATALOG (a Meta product catalog reference) and DOCUMENT (a
 * knowledge-base file in object storage), discriminated by the runtime type of {@link #payload}.
 * Future variants (e.g. report) plug in by adding a new {@link BotAssetData} implementation and a
 * corresponding side table.
 *
 * <p>Ownership is denormalised onto the asset (mirrors {@code Bot}/{@code CatalogItem}) so
 * authorization reads avoid a join. Service-layer code still goes through the bot for mutations.
 */
public final class BotAsset {

  private final BotAssetId id;
  private final BotId botId;
  private final UserId ownerId;
  private String name;
  private BotAssetData payload;
  private final Instant createdAt;
  private Instant updatedAt;

  private BotAsset(
      BotAssetId id,
      BotId botId,
      UserId ownerId,
      String name,
      BotAssetData payload,
      Instant createdAt,
      Instant updatedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
    this.name = requireNonBlank(name, "name");
    this.payload = Objects.requireNonNull(payload, "payload");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
  }

  public static BotAsset createCatalog(
      BotAssetId id,
      BotId botId,
      UserId ownerId,
      String name,
      CatalogAssetData data,
      Instant now) {
    return new BotAsset(id, botId, ownerId, name, data, now, now);
  }

  public static BotAsset createDocument(
      BotAssetId id,
      BotId botId,
      UserId ownerId,
      String name,
      DocumentAssetData data,
      Instant now) {
    return new BotAsset(id, botId, ownerId, name, data, now, now);
  }

  /** Repository-only factory: rebuilds a previously persisted asset. */
  public static BotAsset rehydrate(
      BotAssetId id,
      BotId botId,
      UserId ownerId,
      String name,
      BotAssetData payload,
      Instant createdAt,
      Instant updatedAt) {
    return new BotAsset(id, botId, ownerId, name, payload, createdAt, updatedAt);
  }

  // ── Authorization ──────────────────────────────────────────────────────────

  public void assertOwnedBy(UserId userId) {
    if (!ownerId.equals(userId)) {
      throw new AssetOwnershipException(id, ownerId, userId);
    }
  }

  // ── Settings ───────────────────────────────────────────────────────────────

  public void rename(String name, Instant now) {
    this.name = requireNonBlank(name, "name");
    this.updatedAt = now;
  }

  /** Records that the catalog was connected to the bot's WhatsApp Business Account. Fails if the
   *  asset is not a CATALOG. */
  public void markCatalogWabaConnected(Instant now) {
    CatalogAssetData current = requireCatalog();
    this.payload = current.withWabaConnectedAt(Objects.requireNonNull(now, "now"));
    this.updatedAt = now;
  }

  /** Clears the WhatsApp connection stamp when a check finds the catalog is no longer connected
   *  to the bot's WhatsApp Business Account. Fails if the asset is not a CATALOG. */
  public void clearCatalogWabaConnection(Instant now) {
    CatalogAssetData current = requireCatalog();
    this.payload = current.withWabaConnectedAt(null);
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  /**
   * Updates the cached extracted text on a DOCUMENT asset. Used by the backfill runner that
   * retroactively text-extracts oversized PDFs uploaded before the page-limit fix landed; the
   * storage/url/metadata stay put — only the cached text changes. Fails if the asset is not a
   * DOCUMENT.
   */
  public void replaceDocumentExtractedText(String extractedText, Instant now) {
    DocumentAssetData current = requireDocument();
    this.payload =
        new DocumentAssetData(
            current.storageKey(),
            current.publicUrl(),
            current.contentType(),
            current.sizeBytes(),
            current.originalFilename(),
            extractedText);
    this.updatedAt = now;
  }

  // ── Accessors ──────────────────────────────────────────────────────────────

  public BotAssetId id() { return id; }
  public BotId botId() { return botId; }
  public UserId ownerId() { return ownerId; }
  public String name() { return name; }
  public BotAssetData payload() { return payload; }
  public Instant createdAt() { return createdAt; }
  public Instant updatedAt() { return updatedAt; }

  public BotAssetType type() {
    if (payload instanceof CatalogAssetData) return BotAssetType.CATALOG;
    if (payload instanceof DocumentAssetData) return BotAssetType.DOCUMENT;
    throw new IllegalStateException("unknown payload variant: " + payload.getClass());
  }

  public Optional<CatalogAssetData> catalogData() {
    return payload instanceof CatalogAssetData c ? Optional.of(c) : Optional.empty();
  }

  public Optional<DocumentAssetData> documentData() {
    return payload instanceof DocumentAssetData d ? Optional.of(d) : Optional.empty();
  }

  private CatalogAssetData requireCatalog() {
    if (payload instanceof CatalogAssetData c) {
      return c;
    }
    throw new IllegalStateException(
        "operation is only valid for CATALOG assets; this asset is " + type());
  }

  private DocumentAssetData requireDocument() {
    if (payload instanceof DocumentAssetData d) {
      return d;
    }
    throw new IllegalStateException(
        "operation is only valid for DOCUMENT assets; this asset is " + type());
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
