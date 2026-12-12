package com.expressai.persistence.templatebutton;

import com.expressai.domain.enums.ButtonActionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "template_button_actions")
public class TemplateButtonActionJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "template_name", nullable = false)
  private String templateName;

  @Column(name = "button_index", nullable = false)
  private int buttonIndex;

  @Enumerated(EnumType.STRING)
  @Column(name = "action_type", nullable = false)
  private ButtonActionType actionType;

  @Column(name = "action_param")
  private Integer actionParam;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected TemplateButtonActionJpaEntity() {}

  public TemplateButtonActionJpaEntity(
      String id,
      String botId,
      String templateName,
      int buttonIndex,
      ButtonActionType actionType,
      Integer actionParam,
      Instant createdAt,
      Instant updatedAt) {
    this.id = id;
    this.botId = botId;
    this.templateName = templateName;
    this.buttonIndex = buttonIndex;
    this.actionType = actionType;
    this.actionParam = actionParam;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getTemplateName() { return templateName; }
  public int getButtonIndex() { return buttonIndex; }
  public ButtonActionType getActionType() { return actionType; }
  public Integer getActionParam() { return actionParam; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }
}
