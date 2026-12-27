package com.expressai.persistence.reminder;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "one_shot_reminders")
public class OneShotReminderJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "fire_at", nullable = false)
  private Instant fireAt;

  @Column(name = "instruction", nullable = false, columnDefinition = "text")
  private String instruction;

  @Column(name = "menu_dish", columnDefinition = "text")
  private String menuDish;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "fired_at")
  private Instant firedAt;

  @Column(name = "for_owner", nullable = false)
  private boolean owner;

  public boolean isOwner() { return owner; }

  protected OneShotReminderJpaEntity() {}

  public OneShotReminderJpaEntity(
      String id,
      String conversationId,
      Instant fireAt,
      String instruction,
      String menuDish,
      Instant createdAt,
      Instant firedAt, boolean owner) {
    this.owner = owner;
    this.id = id;
    this.conversationId = conversationId;
    this.fireAt = fireAt;
    this.instruction = instruction;
    this.menuDish = menuDish;
    this.createdAt = createdAt;
    this.firedAt = firedAt;
  }

  public String getId() { return id; }
  public String getConversationId() { return conversationId; }
  public Instant getFireAt() { return fireAt; }
  public String getInstruction() { return instruction; }
  public String getMenuDish() { return menuDish; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getFiredAt() { return firedAt; }

  public void setFireAt(Instant fireAt) { this.fireAt = fireAt; }

  public void setFiredAt(Instant firedAt) { this.firedAt = firedAt; }
}
