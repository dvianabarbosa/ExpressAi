package com.expressai.domain.entity;

import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OneShotReminderId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A single-fire reminder scheduled for a specific {@link Conversation}. Lives alongside the
 *  recurring daily reminder fields on {@link Conversation} but is conceptually distinct: a
 *  one-shot reminder fires exactly once (when {@code fireAt} arrives) and is then marked as
 *  fired so the scheduler skips it on subsequent ticks.
 *
 *  <p>The {@code instruction} field is a short owner/LLM-authored description of what to remind
 *  about (e.g. "Place your marmita order before deliveries close"). At fire time the scheduler
 *  hands it to the LLM in the bot's persona to compose the actual customer-facing message — the
 *  instruction is the WHAT, the LLM picks the HOW. */
public final class OneShotReminder {

  private final boolean owner;
  private final OneShotReminderId id;
  private final ConversationId conversationId;
  private Instant fireAt;
  private final String instruction;
  private final String menuDish;
  private final Instant createdAt;
  private Instant firedAt;

  private OneShotReminder(
      OneShotReminderId id,
      ConversationId conversationId,
      Instant fireAt,
      String instruction,
      String menuDish,
      Instant createdAt,
      Instant firedAt, boolean owner) {
    this.owner = owner;
    this.id = Objects.requireNonNull(id, "id");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.fireAt = Objects.requireNonNull(fireAt, "fireAt");
    this.instruction = requireNonBlank(instruction, "instruction");
    this.menuDish = (menuDish == null || menuDish.isBlank()) ? null : menuDish.trim();
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.firedAt = firedAt;
  }

  public static OneShotReminder create(
      OneShotReminderId id,
      ConversationId conversationId,
      Instant fireAt,
      String instruction,
      String menuDish,
      Instant now) {
    return create(id, conversationId, fireAt, instruction, menuDish, now, false);
  }

  public static OneShotReminder create(OneShotReminderId id, ConversationId conversationId,
      Instant fireAt, String instruction, String menuDish, Instant now, boolean owner) {
    if (fireAt.isBefore(now)) {
      throw new IllegalArgumentException("fireAt must not be in the past");
    }
    return new OneShotReminder(id, conversationId, fireAt, instruction, menuDish, now, null, owner);
  }

  public static OneShotReminder rehydrate(
      OneShotReminderId id,
      ConversationId conversationId,
      Instant fireAt,
      String instruction,
      String menuDish,
      Instant createdAt,
      Instant firedAt, boolean owner) {
    return new OneShotReminder(
        id, conversationId, fireAt, instruction, menuDish, createdAt, firedAt, owner);
  }

  public void markFired(Instant now) {
    Objects.requireNonNull(now, "now");
    if (firedAt != null) {
      throw new IllegalStateException("reminder already fired at " + firedAt);
    }
    this.firedAt = now;
  }

  /** Moves an unfired reminder to a new fire time. Used when a menu-dish reminder is revalidated
   *  at fire time and the dish has moved to a different day — the reminder follows the dish
   *  instead of firing with stale content. */
  public void reschedule(Instant newFireAt) {
    if (firedAt != null) {
      throw new IllegalStateException("cannot reschedule a fired reminder");
    }
    this.fireAt = Objects.requireNonNull(newFireAt, "newFireAt");
  }

  public boolean forOwner() { return owner; }
  public boolean isFired() { return firedAt != null; }

  public OneShotReminderId id() { return id; }
  public ConversationId conversationId() { return conversationId; }
  public Instant fireAt() { return fireAt; }
  public String instruction() { return instruction; }
  public Optional<String> menuDish() { return Optional.ofNullable(menuDish); }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> firedAt() { return Optional.ofNullable(firedAt); }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
