package com.expressai.domain.entity;

import com.expressai.domain.enums.ParkingSessionStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.ParkingSessionId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** One parking operation started in chat: duration + tariff picked from the zone check, the
 *  vehicle's registration (matrícula), and the fee. This row is the enforcement record — the
 *  registry a warden (or the operator's system, once an agreement exists) queries by plate to
 *  see whether a car has an active, paid session. The price is denormalized at creation from the
 *  tariff tables so later ordinance changes never rewrite history. */
public final class ParkingSession {

  private final ParkingSessionId id;
  private final BotId botId;
  private final ConversationId conversationId;
  private final String phone;
  private String plate;
  private final int minutes;
  private final int tarifa;
  private final int priceCents;
  private ParkingSessionStatus status;
  private final Instant createdAt;
  private Instant updatedAt;

  private ParkingSession(
      ParkingSessionId id, BotId botId, ConversationId conversationId, String phone, String plate,
      int minutes, int tarifa, int priceCents, ParkingSessionStatus status, Instant createdAt,
      Instant updatedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.phone = requireNonBlank(phone, "phone");
    this.plate = (plate == null || plate.isBlank()) ? null : plate;
    if (minutes < 1) {
      throw new IllegalArgumentException("minutes must be >= 1");
    }
    if (tarifa < 0 || tarifa > 2) {
      throw new IllegalArgumentException("tarifa must be 0..2");
    }
    if (priceCents < 0) {
      throw new IllegalArgumentException("priceCents must be >= 0");
    }
    this.minutes = minutes;
    this.tarifa = tarifa;
    this.priceCents = priceCents;
    this.status = Objects.requireNonNull(status, "status");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
  }

  /** Starts a session from a duration pick. With a known plate (remembered from the customer's
   *  previous session) it is immediately payable; without one it waits for the matrícula. */
  public static ParkingSession start(
      ParkingSessionId id, BotId botId, ConversationId conversationId, String phone, String plate,
      int minutes, int tarifa, int priceCents, Instant now) {
    boolean hasPlate = plate != null && !plate.isBlank();
    return new ParkingSession(
        id, botId, conversationId, phone, plate, minutes, tarifa, priceCents,
        hasPlate ? ParkingSessionStatus.PENDING_PAYMENT : ParkingSessionStatus.AWAITING_PLATE,
        now, now);
  }

  public static ParkingSession rehydrate(
      ParkingSessionId id, BotId botId, ConversationId conversationId, String phone, String plate,
      int minutes, int tarifa, int priceCents, ParkingSessionStatus status, Instant createdAt,
      Instant updatedAt) {
    return new ParkingSession(
        id, botId, conversationId, phone, plate, minutes, tarifa, priceCents, status, createdAt,
        updatedAt);
  }

  /** Sets (or corrects) the vehicle registration and makes the session payable. */
  public void attachPlate(String plate, Instant now) {
    this.plate = requireNonBlank(plate, "plate");
    if (status == ParkingSessionStatus.AWAITING_PLATE) {
      status = ParkingSessionStatus.PENDING_PAYMENT;
    }
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  public ParkingSessionId id() { return id; }
  public BotId botId() { return botId; }
  public ConversationId conversationId() { return conversationId; }
  public String phone() { return phone; }
  public Optional<String> plate() { return Optional.ofNullable(plate); }
  public int minutes() { return minutes; }
  public int tarifa() { return tarifa; }
  public int priceCents() { return priceCents; }
  public ParkingSessionStatus status() { return status; }
  public Instant createdAt() { return createdAt; }
  public Instant updatedAt() { return updatedAt; }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
