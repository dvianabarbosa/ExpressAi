package com.expressai.persistence.apikey;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "api_keys")
public class ApiKeyJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "name", nullable = false)
  private String name;

  @Column(name = "key_prefix", nullable = false)
  private String keyPrefix;

  @Column(name = "last4", nullable = false)
  private String last4;

  @Column(name = "key_hash", nullable = false)
  private String keyHash;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "last_used_at")
  private Instant lastUsedAt;

  @Column(name = "revoked_at")
  private Instant revokedAt;

  protected ApiKeyJpaEntity() {}

  public ApiKeyJpaEntity(
      String id, String botId, String name, String keyPrefix, String last4, String keyHash,
      Instant createdAt) {
    this.id = id;
    this.botId = botId;
    this.name = name;
    this.keyPrefix = keyPrefix;
    this.last4 = last4;
    this.keyHash = keyHash;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getName() { return name; }
  public String getKeyPrefix() { return keyPrefix; }
  public String getLast4() { return last4; }
  public String getKeyHash() { return keyHash; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getLastUsedAt() { return lastUsedAt; }
  public Instant getRevokedAt() { return revokedAt; }

  public void setLastUsedAt(Instant lastUsedAt) { this.lastUsedAt = lastUsedAt; }
  public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
}
