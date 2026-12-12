package com.expressai.domain.entity;

import com.expressai.domain.enums.CatalogItemType;
import com.expressai.domain.exception.AssetOwnershipException;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.CatalogItemId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Objects;

/**
 * One file (today: image) held inside a CATALOG-type {@link BotAsset}. The binary lives in
 * object storage; the row records the storage location ({@link #storageKey}) and the public
 * fetch URL ({@link #publicUrl}) computed at upload time so callers can render the image
 * without re-querying the storage backend.
 *
 * <p>Ownership is denormalised onto the item for fast authorization — the parent bot asset
 * still owns the relationship, but caching {@code ownerId} here avoids a join on every read.
 * Service-layer code should still go through the parent asset when authorizing mutations.
 */
public final class CatalogItem {

  private final CatalogItemId id;
  private final BotAssetId botAssetId;
  private final UserId ownerId;
  private final CatalogItemType type;
  private final String storageKey;
  private final String publicUrl;
  private final String contentType;
  private final long sizeBytes;
  private final String originalFilename;
  private final Instant createdAt;

  private CatalogItem(
      CatalogItemId id,
      BotAssetId botAssetId,
      UserId ownerId,
      CatalogItemType type,
      String storageKey,
      String publicUrl,
      String contentType,
      long sizeBytes,
      String originalFilename,
      Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botAssetId = Objects.requireNonNull(botAssetId, "botAssetId");
    this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
    this.type = Objects.requireNonNull(type, "type");
    this.storageKey = requireNonBlank(storageKey, "storageKey");
    this.publicUrl = requireNonBlank(publicUrl, "publicUrl");
    this.contentType = requireNonBlank(contentType, "contentType");
    if (sizeBytes < 0) {
      throw new IllegalArgumentException("sizeBytes must not be negative");
    }
    this.sizeBytes = sizeBytes;
    this.originalFilename = requireNonBlank(originalFilename, "originalFilename");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  public static CatalogItem create(
      CatalogItemId id,
      BotAssetId botAssetId,
      UserId ownerId,
      CatalogItemType type,
      String storageKey,
      String publicUrl,
      String contentType,
      long sizeBytes,
      String originalFilename,
      Instant now) {
    return new CatalogItem(
        id, botAssetId, ownerId, type, storageKey, publicUrl,
        contentType, sizeBytes, originalFilename, now);
  }

  /** Repository-only factory. */
  public static CatalogItem rehydrate(
      CatalogItemId id,
      BotAssetId botAssetId,
      UserId ownerId,
      CatalogItemType type,
      String storageKey,
      String publicUrl,
      String contentType,
      long sizeBytes,
      String originalFilename,
      Instant createdAt) {
    return new CatalogItem(
        id, botAssetId, ownerId, type, storageKey, publicUrl,
        contentType, sizeBytes, originalFilename, createdAt);
  }

  public void assertOwnedBy(UserId userId) {
    if (!ownerId.equals(userId)) {
      throw new AssetOwnershipException(botAssetId, ownerId, userId);
    }
  }

  public CatalogItemId id() { return id; }
  public BotAssetId botAssetId() { return botAssetId; }
  public UserId ownerId() { return ownerId; }
  public CatalogItemType type() { return type; }
  public String storageKey() { return storageKey; }
  public String publicUrl() { return publicUrl; }
  public String contentType() { return contentType; }
  public long sizeBytes() { return sizeBytes; }
  public String originalFilename() { return originalFilename; }
  public Instant createdAt() { return createdAt; }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
