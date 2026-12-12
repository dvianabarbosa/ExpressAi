package com.expressai.persistence.asset;

import com.expressai.domain.enums.BotAssetType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Parent row of the joined-inheritance shape. Per-type fields live in {@link
 * CatalogMetadataJpaEntity} / {@link DocumentMetadataJpaEntity}, keyed by this row's id. The
 * adapter loads the appropriate side row based on {@link #assetType}.
 */
@Entity
@Table(name = "bot_assets")
public class BotAssetJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "user_id", nullable = false)
  private String userId;

  @Enumerated(EnumType.STRING)
  @Column(name = "asset_type", nullable = false, length = 32)
  private BotAssetType assetType;

  @Column(name = "name", nullable = false)
  private String name;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected BotAssetJpaEntity() {}

  public BotAssetJpaEntity(String id, String botId, String userId, BotAssetType assetType) {
    this.id = id;
    this.botId = botId;
    this.userId = userId;
    this.assetType = assetType;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getUserId() { return userId; }
  public BotAssetType getAssetType() { return assetType; }
  public String getName() { return name; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }

  public void setName(String v) { this.name = v; }
  public void setCreatedAt(Instant v) { this.createdAt = v; }
  public void setUpdatedAt(Instant v) { this.updatedAt = v; }
}
