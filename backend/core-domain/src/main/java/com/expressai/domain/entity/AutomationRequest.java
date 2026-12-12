package com.expressai.domain.entity;

import com.expressai.domain.enums.AutomationRequestStatus;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Objects;

/** An owner's request for a new automation that doesn't exist yet — the "suggest a new automation"
 *  half of the catalog. Captures the bot's category at submission time so the platform can decide
 *  whether the built automation should be offered to the whole vertical. */
public final class AutomationRequest {

  private final String id;
  private final BotId botId;
  private final UserId requesterId;
  private final BotCategory botCategory;
  private final String description;
  private final AutomationRequestStatus status;
  private final Instant createdAt;

  private AutomationRequest(
      String id,
      BotId botId,
      UserId requesterId,
      BotCategory botCategory,
      String description,
      AutomationRequestStatus status,
      Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.requesterId = Objects.requireNonNull(requesterId, "requesterId");
    this.botCategory = Objects.requireNonNull(botCategory, "botCategory");
    if (description == null || description.isBlank()) {
      throw new IllegalArgumentException("description must not be blank");
    }
    this.description = description.trim();
    this.status = Objects.requireNonNull(status, "status");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  /** Opens a new, pending request. */
  public static AutomationRequest open(
      String id, BotId botId, UserId requesterId, BotCategory botCategory, String description,
      Instant now) {
    return new AutomationRequest(
        id, botId, requesterId, botCategory, description, AutomationRequestStatus.PENDING, now);
  }

  /** Rebuilds a persisted request (including its current status). */
  public static AutomationRequest rehydrate(
      String id, BotId botId, UserId requesterId, BotCategory botCategory, String description,
      AutomationRequestStatus status, Instant createdAt) {
    return new AutomationRequest(
        id, botId, requesterId, botCategory, description, status, createdAt);
  }

  public String id() { return id; }
  public BotId botId() { return botId; }
  public UserId requesterId() { return requesterId; }
  public BotCategory botCategory() { return botCategory; }
  public String description() { return description; }
  public AutomationRequestStatus status() { return status; }
  public Instant createdAt() { return createdAt; }
}
