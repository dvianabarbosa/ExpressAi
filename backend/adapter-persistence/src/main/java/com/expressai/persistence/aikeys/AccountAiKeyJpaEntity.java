package com.expressai.persistence.aikeys;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "account_ai_keys")
public class AccountAiKeyJpaEntity {

  @EmbeddedId private AccountAiKeyId id;

  /** AES-GCM cipher text (SecretCipher, {@code v1:} prefix); never the plaintext key. */
  @Column(name = "key_cipher", nullable = false)
  private String keyCipher;

  @Column(name = "key_last4", nullable = false, length = 4)
  private String keyLast4;

  @Column(name = "status", nullable = false, length = 16)
  private String status;

  @Column(name = "verified_at", nullable = false)
  private Instant verifiedAt;

  @Column(name = "failing_since")
  private Instant failingSince;

  @Column(name = "failing_reason", length = 16)
  private String failingReason;

  @Column(name = "failing_notified_at")
  private Instant failingNotifiedAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected AccountAiKeyJpaEntity() {}

  public AccountAiKeyJpaEntity(AccountAiKeyId id) {
    this.id = id;
  }

  public AccountAiKeyId getId() { return id; }
  public String getKeyCipher() { return keyCipher; }
  public String getKeyLast4() { return keyLast4; }
  public String getStatus() { return status; }
  public Instant getVerifiedAt() { return verifiedAt; }
  public Instant getFailingSince() { return failingSince; }
  public String getFailingReason() { return failingReason; }
  public Instant getFailingNotifiedAt() { return failingNotifiedAt; }
  public Instant getUpdatedAt() { return updatedAt; }

  public void setKeyCipher(String keyCipher) { this.keyCipher = keyCipher; }
  public void setKeyLast4(String keyLast4) { this.keyLast4 = keyLast4; }
  public void setStatus(String status) { this.status = status; }
  public void setVerifiedAt(Instant verifiedAt) { this.verifiedAt = verifiedAt; }
  public void setFailingSince(Instant failingSince) { this.failingSince = failingSince; }
  public void setFailingReason(String failingReason) { this.failingReason = failingReason; }
  public void setFailingNotifiedAt(Instant failingNotifiedAt) {
    this.failingNotifiedAt = failingNotifiedAt;
  }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
