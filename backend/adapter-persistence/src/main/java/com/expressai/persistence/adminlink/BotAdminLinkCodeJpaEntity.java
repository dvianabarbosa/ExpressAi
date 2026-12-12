package com.expressai.persistence.adminlink;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "bot_admin_link_codes")
public class BotAdminLinkCodeJpaEntity {

  @Id
  @Column(name = "bot_id", nullable = false, updatable = false)
  private String botId;

  @Column(name = "code", nullable = false, length = 6)
  private String code;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  // The email-confirmation half of the handshake: all three are null until a texted code
  // matches, and a fresh mint nulls them again.
  @Column(name = "pending_phone", length = 20)
  private String pendingPhone;

  @Column(name = "confirm_token_hash", length = 64)
  private String confirmTokenHash;

  @Column(name = "confirm_expires_at")
  private Instant confirmExpiresAt;

  protected BotAdminLinkCodeJpaEntity() {}

  public BotAdminLinkCodeJpaEntity(String botId, String code, Instant expiresAt) {
    this.botId = botId;
    this.code = code;
    this.expiresAt = expiresAt;
  }

  public String getBotId() { return botId; }
  public String getCode() { return code; }
  public Instant getExpiresAt() { return expiresAt; }
  public String getPendingPhone() { return pendingPhone; }
  public String getConfirmTokenHash() { return confirmTokenHash; }
  public Instant getConfirmExpiresAt() { return confirmExpiresAt; }
  public void setCode(String code) { this.code = code; }
  public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
  public void setPendingPhone(String pendingPhone) { this.pendingPhone = pendingPhone; }
  public void setConfirmTokenHash(String hash) { this.confirmTokenHash = hash; }
  public void setConfirmExpiresAt(Instant at) { this.confirmExpiresAt = at; }
}
