package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MondayMenuVoucherId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A "free Monday menu" voucher earned by a referrer (Cliente A) when {@code milestone} of their
 *  referred customers (each holding a Spanish +34 number) activated the daily-menu reminder. The
 *  voucher is honoured manually by the business when the referrer shows its {@link #code}; the
 *  system tracks it for audit and notifies the referrer. No purchase is required to earn it. */
public final class MondayMenuVoucher {

  private final MondayMenuVoucherId id;
  private final BotId botId;
  private final ConversationId referrerConversationId;
  private final String code;
  /** The qualifying-activation count that triggered this voucher (10, 20, 30, …). */
  private final int milestone;
  private final Instant createdAt;
  private Instant redeemedAt;

  private MondayMenuVoucher(
      MondayMenuVoucherId id,
      BotId botId,
      ConversationId referrerConversationId,
      String code,
      int milestone,
      Instant createdAt,
      Instant redeemedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.referrerConversationId =
        Objects.requireNonNull(referrerConversationId, "referrerConversationId");
    this.code = Objects.requireNonNull(code, "code");
    if (milestone < 1) {
      throw new IllegalArgumentException("milestone must be >= 1");
    }
    this.milestone = milestone;
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.redeemedAt = redeemedAt;
  }

  public static MondayMenuVoucher grant(
      MondayMenuVoucherId id,
      BotId botId,
      ConversationId referrerConversationId,
      String code,
      int milestone,
      Instant now) {
    return new MondayMenuVoucher(id, botId, referrerConversationId, code, milestone, now, null);
  }

  public static MondayMenuVoucher rehydrate(
      MondayMenuVoucherId id,
      BotId botId,
      ConversationId referrerConversationId,
      String code,
      int milestone,
      Instant createdAt,
      Instant redeemedAt) {
    return new MondayMenuVoucher(
        id, botId, referrerConversationId, code, milestone, createdAt, redeemedAt);
  }

  /** Marks the voucher as honoured. Idempotent. */
  public void redeem(Instant now) {
    if (redeemedAt == null) {
      this.redeemedAt = Objects.requireNonNull(now, "now");
    }
  }

  public MondayMenuVoucherId id() { return id; }
  public BotId botId() { return botId; }
  public ConversationId referrerConversationId() { return referrerConversationId; }
  public String code() { return code; }
  public int milestone() { return milestone; }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> redeemedAt() { return Optional.ofNullable(redeemedAt); }
}
