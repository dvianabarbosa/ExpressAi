package com.expressai.persistence.contact;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "bot_contacts")
public class BotContactJpaEntity {

  @EmbeddedId private BotContactId id;

  @Column(name = "name", length = 191)
  private String name;

  @Column(name = "source", nullable = false, length = 16)
  private String source;

  @Column(name = "muted", nullable = false)
  private boolean muted;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected BotContactJpaEntity() {}

  public BotContactJpaEntity(
      BotContactId id, String name, String source, boolean muted, Instant createdAt, Instant updatedAt) {
    this.id = id;
    this.name = name;
    this.source = source;
    this.muted = muted;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
  }

  public BotContactId getId() { return id; }
  public String getName() { return name; }
  public String getSource() { return source; }
  public boolean isMuted() { return muted; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }

  public void setName(String name) { this.name = name; }
  public void setSource(String source) { this.source = source; }
  public void setMuted(boolean muted) { this.muted = muted; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
