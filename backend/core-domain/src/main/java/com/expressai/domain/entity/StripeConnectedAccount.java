package com.expressai.domain.entity;

import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * The Stripe Connect account a user has linked to ExpressAi. One row per user (PK is
 * {@code user_id}); funds from any of the user's bots' Payment-type assets settle here directly,
 * the platform never holds the money.
 *
 * <p>{@link #deauthorizedAt} is set when Stripe fires {@code account.application.deauthorized};
 * the row is kept for audit but the link is treated as broken — any new payment attempt requires
 * the user to re-connect first.
 */
public final class StripeConnectedAccount {

  private final UserId userId;
  private final StripeAccountId stripeAccountId;
  private final String scope;
  private final boolean livemode;
  private final Instant connectedAt;
  private Instant deauthorizedAt;

  private StripeConnectedAccount(
      UserId userId,
      StripeAccountId stripeAccountId,
      String scope,
      boolean livemode,
      Instant connectedAt) {
    this.userId = Objects.requireNonNull(userId, "userId");
    this.stripeAccountId = Objects.requireNonNull(stripeAccountId, "stripeAccountId");
    this.scope = requireNonBlank(scope, "scope");
    this.livemode = livemode;
    this.connectedAt = Objects.requireNonNull(connectedAt, "connectedAt");
  }

  public static StripeConnectedAccount connect(
      UserId userId,
      StripeAccountId stripeAccountId,
      String scope,
      boolean livemode,
      Instant now) {
    return new StripeConnectedAccount(userId, stripeAccountId, scope, livemode, now);
  }

  /** Repository-only factory: rebuilds a previously persisted Connect link. */
  public static StripeConnectedAccount rehydrate(
      UserId userId,
      StripeAccountId stripeAccountId,
      String scope,
      boolean livemode,
      Instant connectedAt,
      Instant deauthorizedAt) {
    StripeConnectedAccount acc =
        new StripeConnectedAccount(userId, stripeAccountId, scope, livemode, connectedAt);
    acc.deauthorizedAt = deauthorizedAt;
    return acc;
  }

  public void deauthorize(Instant now) {
    if (this.deauthorizedAt != null) return;
    this.deauthorizedAt = Objects.requireNonNull(now, "now");
  }

  public boolean isActive() {
    return deauthorizedAt == null;
  }

  public UserId userId() { return userId; }
  public StripeAccountId stripeAccountId() { return stripeAccountId; }
  public String scope() { return scope; }
  public boolean livemode() { return livemode; }
  public Instant connectedAt() { return connectedAt; }
  public Optional<Instant> deauthorizedAt() { return Optional.ofNullable(deauthorizedAt); }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
