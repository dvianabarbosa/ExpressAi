package com.expressai.persistence.parking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "parking_sessions")
public class ParkingSessionJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "phone", nullable = false, length = 32)
  private String phone;

  @Column(name = "plate", length = 16)
  private String plate;

  @Column(name = "minutes", nullable = false)
  private int minutes;

  @Column(name = "tarifa", nullable = false)
  private int tarifa;

  @Column(name = "price_cents", nullable = false)
  private int priceCents;

  @Column(name = "status", nullable = false, length = 24)
  private String status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected ParkingSessionJpaEntity() {}

  public ParkingSessionJpaEntity(
      String id, String botId, String conversationId, String phone, String plate, int minutes,
      int tarifa, int priceCents, String status, Instant createdAt, Instant updatedAt) {
    this.id = id;
    this.botId = botId;
    this.conversationId = conversationId;
    this.phone = phone;
    this.plate = plate;
    this.minutes = minutes;
    this.tarifa = tarifa;
    this.priceCents = priceCents;
    this.status = status;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getConversationId() { return conversationId; }
  public String getPhone() { return phone; }
  public String getPlate() { return plate; }
  public int getMinutes() { return minutes; }
  public int getTarifa() { return tarifa; }
  public int getPriceCents() { return priceCents; }
  public String getStatus() { return status; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }

  public void setPlate(String plate) { this.plate = plate; }
  public void setStatus(String status) { this.status = status; }
  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
