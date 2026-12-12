package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.ReferralId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A double-reward referral link between two conversations of the same bot: the referrer
 *  (Cliente A, who shared their code) and the referee (Cliente B, who arrived via a deep link
 *  "...invitado por &lt;CODE&gt;").
 *
 *  <p>Born {@link Status#PENDING_FIRST_ORDER} the moment the referee is recognised, and flips to
 *  {@link Status#COMPLETED} when the referee finalises their first order — by ANY payment method
 *  (cash, transfer or card). Completion is what unlocks the referrer's reward, so the transition
 *  is driven from the order-finalised path, not from any single payment rail.
 *
 *  <p>One referral exists per referee (a customer can only be referred once); re-entering another
 *  code later is rejected at the application layer by the unique referee constraint. */
public final class Referral {

  public enum Status { PENDING_FIRST_ORDER, COMPLETED }

  private final ReferralId id;
  private final BotId botId;
  private final ConversationId referrerConversationId;
  private final ConversationId refereeConversationId;
  private final String codeUsed;
  private final Instant createdAt;
  private Status status;
  private Instant completedAt;
  /** When this referral's referee activated the daily-menu reminder while holding a Spanish (+34)
   *  number — i.e. when it started counting toward the referrer's free-Monday-menu milestone.
   *  Null until that happens; set at most once (sticky). */
  private Instant reminderQualifiedAt;

  private Referral(
      ReferralId id,
      BotId botId,
      ConversationId referrerConversationId,
      ConversationId refereeConversationId,
      String codeUsed,
      Status status,
      Instant createdAt,
      Instant completedAt,
      Instant reminderQualifiedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.referrerConversationId =
        Objects.requireNonNull(referrerConversationId, "referrerConversationId");
    this.refereeConversationId =
        Objects.requireNonNull(refereeConversationId, "refereeConversationId");
    this.codeUsed = Objects.requireNonNull(codeUsed, "codeUsed");
    this.status = Objects.requireNonNull(status, "status");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.completedAt = completedAt;
    this.reminderQualifiedAt = reminderQualifiedAt;
  }

  public static Referral create(
      ReferralId id,
      BotId botId,
      ConversationId referrerConversationId,
      ConversationId refereeConversationId,
      String codeUsed,
      Instant now) {
    if (referrerConversationId.equals(refereeConversationId)) {
      throw new IllegalArgumentException("a customer cannot refer themselves");
    }
    return new Referral(
        id,
        botId,
        referrerConversationId,
        refereeConversationId,
        codeUsed,
        Status.PENDING_FIRST_ORDER,
        now,
        null,
        null);
  }

  public static Referral rehydrate(
      ReferralId id,
      BotId botId,
      ConversationId referrerConversationId,
      ConversationId refereeConversationId,
      String codeUsed,
      Status status,
      Instant createdAt,
      Instant completedAt,
      Instant reminderQualifiedAt) {
    return new Referral(
        id,
        botId,
        referrerConversationId,
        refereeConversationId,
        codeUsed,
        status,
        createdAt,
        completedAt,
        reminderQualifiedAt);
  }

  /** Marks the referee's first order as finalised. Idempotent — a webhook/tool retry that calls
   *  this twice leaves the first {@code completedAt} untouched and stays COMPLETED. */
  public void complete(Instant now) {
    if (status == Status.COMPLETED) {
      return;
    }
    this.status = Status.COMPLETED;
    this.completedAt = Objects.requireNonNull(now, "now");
  }

  /** Marks the referee's reminder activation toward the milestone. Sticky: returns true only the
   *  first time (so the caller counts it once), false on any later call. */
  public boolean markReminderQualified(Instant now) {
    if (reminderQualifiedAt != null) {
      return false;
    }
    this.reminderQualifiedAt = Objects.requireNonNull(now, "now");
    return true;
  }

  public boolean isReminderQualified() {
    return reminderQualifiedAt != null;
  }

  public Optional<Instant> reminderQualifiedAt() {
    return Optional.ofNullable(reminderQualifiedAt);
  }

  public boolean isPending() {
    return status == Status.PENDING_FIRST_ORDER;
  }

  public ReferralId id() { return id; }
  public BotId botId() { return botId; }
  public ConversationId referrerConversationId() { return referrerConversationId; }
  public ConversationId refereeConversationId() { return refereeConversationId; }
  public String codeUsed() { return codeUsed; }
  public Status status() { return status; }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> completedAt() { return Optional.ofNullable(completedAt); }
}
