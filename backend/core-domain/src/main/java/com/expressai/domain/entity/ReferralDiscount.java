package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.ReferralDiscountId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A percentage discount a conversation is entitled to, as part of the referral programme. The
 *  same shape serves both sides of a referral:
 *
 *  <ul>
 *    <li>{@link Reason#REFERRED_SIGNUP} — the referee's discount on their first order;
 *    <li>{@link Reason#REFERRER_REWARD} — the referrer's reward, minted once their referee's first
 *        order is finalised.
 *  </ul>
 *
 *  <p>Deliberately payment-agnostic: it only encodes the entitlement ("this customer gets X% off").
 *  The bot uses {@link #discountMinor}/{@link #totalAfterDiscountMinor} to quote the amount due —
 *  which the customer may settle in cash, by transfer or by card — and flips the discount to
 *  {@link Status#APPLIED} when the order is finalised, leaving a durable record that it was used. */
public final class ReferralDiscount {

  public enum Reason { REFERRED_SIGNUP, REFERRER_REWARD }

  public enum Status { PENDING, APPLIED }

  private final ReferralDiscountId id;
  private final BotId botId;
  private final ConversationId conversationId;
  private final int percentOff;
  private final Reason reason;
  private final String code;
  private final Instant createdAt;
  private Status status;
  private Instant appliedAt;
  private Instant customerNotifiedAt;

  private ReferralDiscount(
      ReferralDiscountId id,
      BotId botId,
      ConversationId conversationId,
      int percentOff,
      Reason reason,
      String code,
      Status status,
      Instant createdAt,
      Instant appliedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.percentOff = requireValidPercent(percentOff);
    this.reason = Objects.requireNonNull(reason, "reason");
    this.code = Objects.requireNonNull(code, "code");
    this.status = Objects.requireNonNull(status, "status");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.appliedAt = appliedAt;
  }

  public static ReferralDiscount pending(
      ReferralDiscountId id,
      BotId botId,
      ConversationId conversationId,
      int percentOff,
      Reason reason,
      String code,
      Instant now) {
    return new ReferralDiscount(
        id, botId, conversationId, percentOff, reason, code, Status.PENDING, now, null);
  }

  public static ReferralDiscount rehydrate(
      ReferralDiscountId id,
      BotId botId,
      ConversationId conversationId,
      int percentOff,
      Reason reason,
      String code,
      Status status,
      Instant createdAt,
      Instant appliedAt) {
    return new ReferralDiscount(
        id, botId, conversationId, percentOff, reason, code, status, createdAt, appliedAt);
  }

  /** Records that the discount was used on a finalised order. Idempotent — re-applying keeps the
   *  original {@code appliedAt}. */
  public void markApplied(Instant now) {
    if (status == Status.APPLIED) {
      return;
    }
    this.status = Status.APPLIED;
    this.appliedAt = Objects.requireNonNull(now, "now");
  }

  /** Records that the customer was actually TOLD they hold this discount (welcome message, reward
   *  notice inside the 24h window, or the bot announcing it on their next message). Distinct from
   *  {@link #markApplied}: a reward whose WhatsApp template notification could not be delivered
   *  stays un-notified, and the bot leads with the news the next time the customer writes.
   *  Idempotent — keeps the first timestamp. Kept out of {@code rehydrate} on purpose (signature
   *  stability); adapters set it post-rehydrate. */
  public void markCustomerNotified(Instant now) {
    if (customerNotifiedAt == null) {
      this.customerNotifiedAt = Objects.requireNonNull(now, "now");
    }
  }

  /** The discount amount, in minor units (e.g. céntimos), for a given subtotal. Rounded
   *  HALF_UP to the nearest minor unit so the quoted total is exact. */
  public long discountMinor(long subtotalMinor) {
    if (subtotalMinor < 0) {
      throw new IllegalArgumentException("subtotalMinor must not be negative");
    }
    return BigDecimal.valueOf(subtotalMinor)
        .multiply(BigDecimal.valueOf(percentOff))
        .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
        .longValueExact();
  }

  /** The amount the customer pays after the discount, in minor units. */
  public long totalAfterDiscountMinor(long subtotalMinor) {
    return subtotalMinor - discountMinor(subtotalMinor);
  }

  public boolean isPending() {
    return status == Status.PENDING;
  }

  public ReferralDiscountId id() { return id; }
  public BotId botId() { return botId; }
  public ConversationId conversationId() { return conversationId; }
  public int percentOff() { return percentOff; }
  public Reason reason() { return reason; }
  public String code() { return code; }
  public Status status() { return status; }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> appliedAt() { return Optional.ofNullable(appliedAt); }
  public Optional<Instant> customerNotifiedAt() { return Optional.ofNullable(customerNotifiedAt); }

  private static int requireValidPercent(int percentOff) {
    if (percentOff < 1 || percentOff > 100) {
      throw new IllegalArgumentException("percentOff must be 1..100");
    }
    return percentOff;
  }
}
