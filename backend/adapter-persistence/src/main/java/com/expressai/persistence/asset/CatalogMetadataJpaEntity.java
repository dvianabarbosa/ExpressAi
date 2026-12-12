package com.expressai.persistence.asset;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Side row holding the Meta Graph coordinates for a CATALOG-type {@link BotAssetJpaEntity}. PK
 * is the same as the parent's id (1:1 join); DB-level CASCADE removes this row with the parent.
 */
@Entity
@Table(name = "catalog_metadata")
public class CatalogMetadataJpaEntity {

  @Id
  @Column(name = "bot_asset_id", nullable = false, updatable = false)
  private String botAssetId;

  @Column(name = "meta_catalog_id", nullable = false, length = 191)
  private String metaCatalogId;

  @Column(name = "business_id", nullable = false, length = 191)
  private String businessId;

  @Column(name = "origin", nullable = false, length = 16)
  private String origin;

  @Column(name = "waba_connected_at")
  private java.time.Instant wabaConnectedAt;

  protected CatalogMetadataJpaEntity() {}

  public CatalogMetadataJpaEntity(String botAssetId) {
    this.botAssetId = botAssetId;
  }

  public String getBotAssetId() { return botAssetId; }
  public String getMetaCatalogId() { return metaCatalogId; }
  public String getBusinessId() { return businessId; }
  public String getOrigin() { return origin; }
  public java.time.Instant getWabaConnectedAt() { return wabaConnectedAt; }

  public void setMetaCatalogId(String v) { this.metaCatalogId = v; }
  public void setBusinessId(String v) { this.businessId = v; }
  public void setOrigin(String v) { this.origin = v; }
  public void setWabaConnectedAt(java.time.Instant v) { this.wabaConnectedAt = v; }
}
