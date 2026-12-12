package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.DailyManualOrderId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/** An offline (in-person / phone) order the owner records by hand, counting toward a delivery day's
 *  batch the same as a customer pledge. Lets walk-in demand pull the kitchen toward its minimum, so
 *  the live {@code X/N} tally customers see already reflects orders that never came through WhatsApp.
 *
 *  <p>Kept separate from {@link DailyOrderPledge} (which is always tied to a customer conversation):
 *  a manual order has no conversation, just a ration count and an optional note (e.g. the buyer's
 *  name). The day's effective total is the sum of pledges plus the sum of manual orders. */
public final class DailyManualOrder {

  private final DailyManualOrderId id;
  private final BotId botId;
  private final LocalDate serviceDate;
  private final int rations;
  private final String note;
  private final Instant createdAt;

  private DailyManualOrder(
      DailyManualOrderId id,
      BotId botId,
      LocalDate serviceDate,
      int rations,
      String note,
      Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.serviceDate = Objects.requireNonNull(serviceDate, "serviceDate");
    if (rations < 1) {
      throw new IllegalArgumentException("rations must be >= 1");
    }
    this.rations = rations;
    this.note = (note == null || note.isBlank()) ? null : note.trim();
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  public static DailyManualOrder create(
      DailyManualOrderId id,
      BotId botId,
      LocalDate serviceDate,
      int rations,
      String note,
      Instant now) {
    return new DailyManualOrder(id, botId, serviceDate, rations, note, now);
  }

  public static DailyManualOrder rehydrate(
      DailyManualOrderId id,
      BotId botId,
      LocalDate serviceDate,
      int rations,
      String note,
      Instant createdAt) {
    return new DailyManualOrder(id, botId, serviceDate, rations, note, createdAt);
  }

  public DailyManualOrderId id() { return id; }
  public BotId botId() { return botId; }
  public LocalDate serviceDate() { return serviceDate; }
  public int rations() { return rations; }
  public Optional<String> note() { return Optional.ofNullable(note); }
  public Instant createdAt() { return createdAt; }
}
