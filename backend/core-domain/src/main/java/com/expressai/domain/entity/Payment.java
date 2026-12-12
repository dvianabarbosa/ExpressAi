package com.expressai.domain.entity;

import com.expressai.domain.enums.PaymentStatus;
import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.PaymentId;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * One Stripe checkout attempt originating from a bot conversation. Lifecycle: minted in
 * {@link PaymentStatus#PENDING} when the LLM hands the user a payment link, then transitions to a
 * terminal state via a Stripe webhook event.
 *
 * <p>The {@link PaymentId} is sent to Stripe as {@code client_reference_id}, so the webhook
 * handler can resolve the conversation without an additional lookup table.
 */
public final class Payment {

  private final PaymentId id;
  private final BotId botId;
  /** Historical anchor of the retired payment-link path (PAYMENT-type assets, dropped in V110):
   *  null for every payment minted since, because Checkout Sessions built from catalog products
   *  have no single asset. The column stays so old ledger rows keep their shape. */
  private final BotAssetId botAssetId;
  private final ConversationId conversationId;
  private final UserId ownerUserId;
  private final StripeAccountId stripeAccountId;
  private String stripeCheckoutSessionId;
  /** The full Stripe-hosted checkout URL (including #fid fragment). Stored so a short URL on
   *  our domain can 302-redirect to it without an extra Stripe API round-trip per click. */
  private String stripeCheckoutUrl;
  private String stripePaymentIntentId;
  private PaymentStatus status;
  private Long amountMinor;
  private String currency;
  /** Set when this payment PRE-PAYS a batch pledge (pay-first bots) — the link the owner's
   *  cancel-day refund walks to find the money to return. Null for every other checkout. */
  private DailyOrderPledgeId dailyOrderPledgeId;
  private final Instant createdAt;
  private Instant completedAt;

  private Payment(
      PaymentId id,
      BotId botId,
      BotAssetId botAssetId,
      ConversationId conversationId,
      UserId ownerUserId,
      StripeAccountId stripeAccountId,
      PaymentStatus status,
      Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.botAssetId = botAssetId; // nullable; see field doc
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.ownerUserId = Objects.requireNonNull(ownerUserId, "ownerUserId");
    this.stripeAccountId = Objects.requireNonNull(stripeAccountId, "stripeAccountId");
    this.status = Objects.requireNonNull(status, "status");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  /** Catalog-products / dynamic Checkout Session path: no single anchor asset, so {@code botAssetId}
   *  stays null. The Stripe session id is recorded via {@link #markCheckoutSessionCreated}
   *  immediately after Stripe returns it. */
  public static Payment startForCheckoutSession(
      PaymentId id,
      BotId botId,
      ConversationId conversationId,
      UserId ownerUserId,
      StripeAccountId stripeAccountId,
      Instant now) {
    return new Payment(
        id, botId, null, conversationId, ownerUserId, stripeAccountId,
        PaymentStatus.PENDING, now);
  }

  /** Records the Stripe Checkout Session id + URL once Stripe returns them (used by the
   *  catalog-products flow; for Payment Links the session id only appears on the completion
   *  event and there's no separate URL to store). */
  public void markCheckoutSessionCreated(String stripeCheckoutSessionId, String stripeCheckoutUrl) {
    if (stripeCheckoutSessionId == null || stripeCheckoutSessionId.isBlank()) {
      throw new IllegalArgumentException("stripeCheckoutSessionId must not be blank");
    }
    if (status != PaymentStatus.PENDING) {
      throw new IllegalStateException(
          "cannot record checkout session on a " + status + " payment: " + id);
    }
    this.stripeCheckoutSessionId = stripeCheckoutSessionId;
    this.stripeCheckoutUrl = stripeCheckoutUrl;
  }

  /** Repository-only factory: rebuilds a previously persisted payment. */
  public static Payment rehydrate(
      PaymentId id,
      BotId botId,
      BotAssetId botAssetId,
      ConversationId conversationId,
      UserId ownerUserId,
      StripeAccountId stripeAccountId,
      String stripeCheckoutSessionId,
      String stripeCheckoutUrl,
      String stripePaymentIntentId,
      PaymentStatus status,
      Long amountMinor,
      String currency,
      Instant createdAt,
      Instant completedAt) {
    Payment p =
        new Payment(
            id, botId, botAssetId, conversationId, ownerUserId, stripeAccountId, status, createdAt);
    p.stripeCheckoutSessionId = stripeCheckoutSessionId;
    p.stripeCheckoutUrl = stripeCheckoutUrl;
    p.stripePaymentIntentId = stripePaymentIntentId;
    p.amountMinor = amountMinor;
    p.currency = currency;
    p.completedAt = completedAt;
    return p;
  }

  /**
   * Records a successful Stripe checkout. Idempotent at the aggregate level: re-applying the same
   * completion (Stripe retries) is a no-op, but a different completion against the same payment is
   * a programming error and fails fast.
   */
  public void markCompleted(
      String stripeCheckoutSessionId,
      String stripePaymentIntentId,
      Long amountMinor,
      String currency,
      Instant now) {
    Objects.requireNonNull(stripeCheckoutSessionId, "stripeCheckoutSessionId");
    Objects.requireNonNull(stripePaymentIntentId, "stripePaymentIntentId");
    if (status == PaymentStatus.COMPLETED) {
      if (!stripeCheckoutSessionId.equals(this.stripeCheckoutSessionId)
          || !stripePaymentIntentId.equals(this.stripePaymentIntentId)) {
        throw new IllegalStateException(
            "payment " + id + " already completed with a different Stripe session");
      }
      return;
    }
    if (status.isTerminal()) {
      throw new IllegalStateException(
          "cannot mark " + status + " payment as COMPLETED: " + id);
    }
    this.stripeCheckoutSessionId = stripeCheckoutSessionId;
    this.stripePaymentIntentId = stripePaymentIntentId;
    this.amountMinor = amountMinor;
    this.currency = currency == null ? null : currency.toUpperCase();
    this.status = PaymentStatus.COMPLETED;
    this.completedAt = Objects.requireNonNull(now, "now");
  }

  /** Binds this payment to the batch pledge it pre-pays. Kept out of the factories/rehydrate
   *  signatures (single-purpose, mostly-null column); the pledge-checkout service calls it at
   *  mint time and the repository on rehydrate. */
  public void linkDailyOrderPledge(DailyOrderPledgeId pledgeId) {
    this.dailyOrderPledgeId = pledgeId;
  }

  /** Records that a COMPLETED payment was returned to the customer in full. Idempotent: already
   *  REFUNDED is a no-op; refunding a non-completed payment is a programming error. */
  public void markRefunded(Instant now) {
    if (status == PaymentStatus.REFUNDED) return;
    if (status != PaymentStatus.COMPLETED) {
      throw new IllegalStateException("cannot refund a " + status + " payment: " + id);
    }
    this.status = PaymentStatus.REFUNDED;
    this.completedAt = Objects.requireNonNull(now, "now");
  }

  public void markFailed(Instant now) {
    if (status.isTerminal()) return;
    this.status = PaymentStatus.FAILED;
    this.completedAt = Objects.requireNonNull(now, "now");
  }

  public void markExpired(Instant now) {
    if (status.isTerminal()) return;
    this.status = PaymentStatus.EXPIRED;
    this.completedAt = Objects.requireNonNull(now, "now");
  }

  public PaymentId id() { return id; }
  public BotId botId() { return botId; }
  public Optional<BotAssetId> botAssetId() { return Optional.ofNullable(botAssetId); }
  public ConversationId conversationId() { return conversationId; }
  public UserId ownerUserId() { return ownerUserId; }
  public StripeAccountId stripeAccountId() { return stripeAccountId; }
  public Optional<String> stripeCheckoutSessionId() { return Optional.ofNullable(stripeCheckoutSessionId); }
  public Optional<String> stripeCheckoutUrl() { return Optional.ofNullable(stripeCheckoutUrl); }
  public Optional<String> stripePaymentIntentId() { return Optional.ofNullable(stripePaymentIntentId); }
  public PaymentStatus status() { return status; }
  public Optional<Long> amountMinor() { return Optional.ofNullable(amountMinor); }
  public Optional<String> currency() { return Optional.ofNullable(currency); }
  public Optional<DailyOrderPledgeId> dailyOrderPledgeId() {
    return Optional.ofNullable(dailyOrderPledgeId);
  }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> completedAt() { return Optional.ofNullable(completedAt); }
}
