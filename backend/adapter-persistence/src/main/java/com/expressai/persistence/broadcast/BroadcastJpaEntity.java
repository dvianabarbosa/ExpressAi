package com.expressai.persistence.broadcast;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;

@Entity
@Table(name = "broadcasts")
public class BroadcastJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "template_name", nullable = false)
  private String templateName;

  @Column(name = "language", nullable = false)
  private String language;

  @Convert(converter = StringListJsonConverter.class)
  @Column(name = "header_params", columnDefinition = "text")
  private List<String> headerParams;

  @Convert(converter = StringListJsonConverter.class)
  @Column(name = "body_params", columnDefinition = "text")
  private List<String> bodyParams;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected BroadcastJpaEntity() {}

  public BroadcastJpaEntity(
      String id,
      String botId,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      Instant createdAt) {
    this.id = id;
    this.botId = botId;
    this.templateName = templateName;
    this.language = language;
    this.headerParams = headerParams;
    this.bodyParams = bodyParams;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getTemplateName() { return templateName; }
  public String getLanguage() { return language; }
  public List<String> getHeaderParams() { return headerParams == null ? List.of() : headerParams; }
  public List<String> getBodyParams() { return bodyParams == null ? List.of() : bodyParams; }
  public Instant getCreatedAt() { return createdAt; }
}
