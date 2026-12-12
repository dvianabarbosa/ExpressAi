package com.expressai.persistence.pledge;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "daily_order_pledges")
public class DailyOrderPledgeJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "service_date", nullable = false)
  private LocalDate serviceDate;

  @Column(name = "quantity", nullable = false)
  private int quantity;

  @Column(name = "paid_quantity", nullable = false)
  private int paidQuantity;

  @Column(name = "paid_at")
  private Instant paidAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected DailyOrderPledgeJpaEntity() {}

  public DailyOrderPledgeJpaEntity(
      String id,
      String botId,
      String conversationId,
      LocalDate serviceDate,
      int quantity,
      Instant createdAt,
      Instant updatedAt) {
    this.id = id;
    this.botId = botId;
    this.conversationId = conversationId;
    this.serviceDate = serviceDate;
    this.quantity = quantity;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getConversationId() { return conversationId; }
  public LocalDate getServiceDate() { return serviceDate; }
  public int getQuantity() { return quantity; }
  public int getPaidQuantity() { return paidQuantity; }
  public Instant getPaidAt() { return paidAt; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }

  public void setQuantity(int quantity) { this.quantity = quantity; }
  public void setPaidQuantity(int paidQuantity) { this.paidQuantity = paidQuantity; }
  public void setPaidAt(Instant paidAt) { this.paidAt = paidAt; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
