package com.expressai.domain.entity;

import com.expressai.domain.id.ApiKeyId;
import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * A per-bot credential for the public REST API. Only the SHA-256 hash of the raw key is stored;
 * {@code keyPrefix} + {@code last4} exist purely so owners can recognize a key in the dashboard.
 * The raw key is shown once at creation and never again.
 */
public final class ApiKey {

  private final ApiKeyId id;
  private final BotId botId;
  private final String name;
  private final String keyPrefix;
  private final String last4;
  private final String keyHash;
  private final Instant createdAt;
  private Instant lastUsedAt;
  private Instant revokedAt;

  private ApiKey(
      ApiKeyId id, BotId botId, String name, String keyPrefix, String last4, String keyHash,
      Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.name = requireNonBlank(name, "name");
    this.keyPrefix = requireNonBlank(keyPrefix, "keyPrefix");
    this.last4 = requireNonBlank(last4, "last4");
    this.keyHash = requireNonBlank(keyHash, "keyHash");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  public static ApiKey create(
      ApiKeyId id, BotId botId, String name, String keyPrefix, String last4, String keyHash,
      Instant now) {
    return new ApiKey(id, botId, name, keyPrefix, last4, keyHash, now);
  }

  public static ApiKey rehydrate(
      ApiKeyId id, BotId botId, String name, String keyPrefix, String last4, String keyHash,
      Instant createdAt, Instant lastUsedAt, Instant revokedAt) {
    ApiKey key = new ApiKey(id, botId, name, keyPrefix, last4, keyHash, createdAt);
    key.lastUsedAt = lastUsedAt;
    key.revokedAt = revokedAt;
    return key;
  }

  public void revoke(Instant now) {
    if (revokedAt == null) {
      revokedAt = Objects.requireNonNull(now, "now");
    }
  }

  public void recordUsed(Instant now) {
    this.lastUsedAt = Objects.requireNonNull(now, "now");
  }

  public boolean isActive() {
    return revokedAt == null;
  }

  public ApiKeyId id() { return id; }
  public BotId botId() { return botId; }
  public String name() { return name; }
  public String keyPrefix() { return keyPrefix; }
  public String last4() { return last4; }
  public String keyHash() { return keyHash; }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> lastUsedAt() { return Optional.ofNullable(lastUsedAt); }
  public Optional<Instant> revokedAt() { return Optional.ofNullable(revokedAt); }

  private static String requireNonBlank(String value, String name) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(name + " must not be blank");
    }
    return value;
  }
}
