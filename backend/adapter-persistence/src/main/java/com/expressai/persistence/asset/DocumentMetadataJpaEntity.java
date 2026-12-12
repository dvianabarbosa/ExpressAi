package com.expressai.persistence.asset;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Side row holding storage + extracted-text data for a DOCUMENT-type {@link BotAssetJpaEntity}.
 * PK is the same as the parent's id (1:1 join); DB-level CASCADE removes this row with the
 * parent.
 */
@Entity
@Table(name = "document_metadata")
public class DocumentMetadataJpaEntity {

  @Id
  @Column(name = "bot_asset_id", nullable = false, updatable = false)
  private String botAssetId;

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

  @Column(name = "extracted_text", nullable = false, columnDefinition = "TEXT")
  private String extractedText = "";

  protected DocumentMetadataJpaEntity() {}

  public DocumentMetadataJpaEntity(String botAssetId) {
    this.botAssetId = botAssetId;
  }

  public String getBotAssetId() { return botAssetId; }
  public String getStorageKey() { return storageKey; }
  public String getPublicUrl() { return publicUrl; }
  public String getContentType() { return contentType; }
  public long getSizeBytes() { return sizeBytes; }
  public String getOriginalFilename() { return originalFilename; }
  public String getExtractedText() { return extractedText; }

  public void setStorageKey(String v) { this.storageKey = v; }
  public void setPublicUrl(String v) { this.publicUrl = v; }
  public void setContentType(String v) { this.contentType = v; }
  public void setSizeBytes(long v) { this.sizeBytes = v; }
  public void setOriginalFilename(String v) { this.originalFilename = v; }
  public void setExtractedText(String v) { this.extractedText = v == null ? "" : v; }
}
