package com.expressai.persistence.asset;

import com.expressai.domain.enums.CatalogItemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One item (today: image) inside a CATALOG-type bot asset. Maps to {@code catalog_items}, which
 * was renamed in V10 from the legacy {@code catalog_assets} table; the column once called
 * {@code catalog_id} is now {@code bot_asset_id} pointing at {@link BotAssetJpaEntity}.
 */
@Entity
@Table(name = "catalog_items")
public class CatalogItemJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_asset_id", nullable = false)
  private String botAssetId;

  @Column(name = "user_id", nullable = false)
  private String userId;

  @Enumerated(EnumType.STRING)
  @Column(name = "type", nullable = false, length = 32)
  private CatalogItemType type;

  @Column(name = "storage_key", nullable = false)
  private String storageKey;

  @Column(name = "public_url", nullable = false)
  private String publicUrl;

  @Column(name = "content_type", nullable = false, length = 127)
  private String contentType;

  @Column(name = "size_bytes", nullable = false)
  private long sizeBytes;

  @Column(name = "original_filename", nullable = false)
  private String originalFilename;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected CatalogItemJpaEntity() {}

  public CatalogItemJpaEntity(String id, String botAssetId, String userId) {
    this.id = id;
    this.botAssetId = botAssetId;
    this.userId = userId;
  }

  public String getId() { return id; }
  public String getBotAssetId() { return botAssetId; }
  public String getUserId() { return userId; }
  public CatalogItemType getType() { return type; }
  public String getStorageKey() { return storageKey; }
  public String getPublicUrl() { return publicUrl; }
  public String getContentType() { return contentType; }
  public long getSizeBytes() { return sizeBytes; }
  public String getOriginalFilename() { return originalFilename; }
  public Instant getCreatedAt() { return createdAt; }

  public void setType(CatalogItemType v) { this.type = v; }
  public void setStorageKey(String v) { this.storageKey = v; }
  public void setPublicUrl(String v) { this.publicUrl = v; }
  public void setContentType(String v) { this.contentType = v; }
  public void setSizeBytes(long v) { this.sizeBytes = v; }
  public void setOriginalFilename(String v) { this.originalFilename = v; }
  public void setCreatedAt(Instant v) { this.createdAt = v; }
}
