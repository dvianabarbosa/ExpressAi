package com.expressai.persistence.templateheader;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "template_header_images")
public class TemplateHeaderImageJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "template_name", nullable = false)
  private String templateName;

  @Column(name = "storage_key", nullable = false)
  private String storageKey;

  @Column(name = "mime_type", nullable = false)
  private String mimeType;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected TemplateHeaderImageJpaEntity() {}

  public TemplateHeaderImageJpaEntity(
      String id,
      String botId,
      String templateName,
      String storageKey,
      String mimeType,
      Instant createdAt,
      Instant updatedAt) {
    this.id = id;
    this.botId = botId;
    this.templateName = templateName;
    this.storageKey = storageKey;
    this.mimeType = mimeType;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getTemplateName() { return templateName; }
  public String getStorageKey() { return storageKey; }
  public String getMimeType() { return mimeType; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }
}
