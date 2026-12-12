package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/** A customer's pre-order pledge for a single delivery day, captured when they tap a quick-reply
 *  button on the morning batch broadcast ("Pedir 1 ración" / "Pedir 2 raciones").
 *
 *  <p>One pledge exists per {@code (botId, conversationId, serviceDate)} — re-tapping the button
 *  updates the {@link #quantity} via {@link #changeQuantity} rather than creating a second row, so
 *  the day's running total never double-counts a customer. The day's batch total is the sum of
 *  {@code quantity} across all pledges for a {@code serviceDate}; the kitchen "opens" once that sum
 *  reaches the bot's configured minimum (see {@link Bot#batchMinRations()}).
 *
 *  <p>For pay-first bots ({@link Bot#batchPrepayEnabled()}) the pledge also tracks how many of the
 *  pledged rations have been PAID via Stripe Checkout ({@link #paidQuantity}). Only paid rations
 *  count toward the day's tally and only paid rations are delivered; {@link #recordPayment} is
 *  applied by the Stripe webhook when the customer completes the checkout.
 *
 *  <p>{@code serviceDate} is the bot-local calendar day the food is FOR — not necessarily the day
 *  the button was tapped. A tap after the bot's same-day order cutoff counts toward the next
 *  available day; the resolution lives in the application layer, which knows the bot's clock. */
public final class DailyOrderPledge {

  private final DailyOrderPledgeId id;
  private final BotId botId;
  private final ConversationId conversationId;
  private final LocalDate serviceDate;
  private int quantity;
  private int paidQuantity;
  private Instant paidAt;
  private final Instant createdAt;
  private Instant updatedAt;

  private DailyOrderPledge(
      DailyOrderPledgeId id,
      BotId botId,
      ConversationId conversationId,
      LocalDate serviceDate,
      int quantity,
      int paidQuantity,
      Instant paidAt,
      Instant createdAt,
      Instant updatedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.serviceDate = Objects.requireNonNull(serviceDate, "serviceDate");
    this.quantity = requirePositive(quantity);
    if (paidQuantity < 0) {
      throw new IllegalArgumentException("paidQuantity must be >= 0");
    }
    this.paidQuantity = paidQuantity;
    this.paidAt = paidAt;
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
  }

  public static DailyOrderPledge create(
      DailyOrderPledgeId id,
      BotId botId,
      ConversationId conversationId,
      LocalDate serviceDate,
      int quantity,
      Instant now) {
    return new DailyOrderPledge(id, botId, conversationId, serviceDate, quantity, 0, null, now, now);
  }

  public static DailyOrderPledge rehydrate(
      DailyOrderPledgeId id,
      BotId botId,
      ConversationId conversationId,
      LocalDate serviceDate,
      int quantity,
      int paidQuantity,
      Instant paidAt,
      Instant createdAt,
      Instant updatedAt) {
    return new DailyOrderPledge(
        id, botId, conversationId, serviceDate, quantity, paidQuantity, paidAt, createdAt,
        updatedAt);
  }

  /** Replaces the pledged quantity (e.g. customer first tapped "1 ración" then "2 raciones").
   *  Idempotent re-tap semantics: the latest tap wins, it does not accumulate. Never drops below
   *  {@link #paidQuantity} — money already collected can't be un-pledged from chat; refunds are an
   *  operator action in Stripe. */
  public void changeQuantity(int quantity, Instant now) {
    this.quantity = Math.max(requirePositive(quantity), paidQuantity);
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  /** Applies a completed Stripe payment covering {@code rations} rations. Raises {@link #quantity}
   *  too when the customer paid for more than they last pledged (two checkouts can complete out of
   *  order) so {@code paidQuantity <= quantity} always holds. */
  public void recordPayment(int rations, Instant now) {
    this.paidQuantity += requirePositive(rations);
    this.quantity = Math.max(quantity, paidQuantity);
    this.paidAt = Objects.requireNonNull(now, "now");
    this.updatedAt = now;
  }

  /** Rations pledged but not yet paid — what the next checkout should charge for. */
  public int unpaidQuantity() {
    return quantity - paidQuantity;
  }

  public DailyOrderPledgeId id() { return id; }
  public BotId botId() { return botId; }
  public ConversationId conversationId() { return conversationId; }
  public LocalDate serviceDate() { return serviceDate; }
  public int quantity() { return quantity; }
  public int paidQuantity() { return paidQuantity; }
  public Optional<Instant> paidAt() { return Optional.ofNullable(paidAt); }
  public Instant createdAt() { return createdAt; }
  public Instant updatedAt() { return updatedAt; }

  private static int requirePositive(int quantity) {
    if (quantity < 1) {
      throw new IllegalArgumentException("quantity must be >= 1");
    }
    return quantity;
  }
}
