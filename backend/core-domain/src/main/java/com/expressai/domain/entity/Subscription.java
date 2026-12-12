package com.expressai.domain.entity;

import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.SubscriptionStatus;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * An account's subscription to a self-serve {@link Plan}. One per {@link User}. The <em>absence</em>
 * of a subscription means the implicit {@link Plan#FREE} tier — callers should treat a missing row
 * as FREE rather than an error. The Stripe fields stay null until the account upgrades through
 * Checkout (Phase B).
 */
public final class Subscription {

  private final UserId userId;
  private Plan plan;
  private SubscriptionStatus status;
  private String stripeCustomerId;
  private String stripeSubscriptionId;
  private Instant currentPeriodEnd;
  private boolean cancelAtPeriodEnd;
  private final Instant createdAt;
  private Instant updatedAt;

  private Subscription(
      UserId userId,
      Plan plan,
      SubscriptionStatus status,
      String stripeCustomerId,
      String stripeSubscriptionId,
      Instant currentPeriodEnd,
      boolean cancelAtPeriodEnd,
      Instant createdAt,
      Instant updatedAt) {
    this.userId = Objects.requireNonNull(userId, "userId");
    this.plan = Objects.requireNonNull(plan, "plan");
    this.status = Objects.requireNonNull(status, "status");
    this.stripeCustomerId = stripeCustomerId;
    this.stripeSubscriptionId = stripeSubscriptionId;
    this.currentPeriodEnd = currentPeriodEnd;
    this.cancelAtPeriodEnd = cancelAtPeriodEnd;
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
  }

  /** A fresh FREE-tier subscription for a new account. */
  public static Subscription free(UserId userId, Instant now) {
    return new Subscription(
        userId, Plan.FREE, SubscriptionStatus.ACTIVE, null, null, null, false, now, now);
  }

  /** Factory used by repositories to rebuild a persisted subscription. */
  public static Subscription rehydrate(
      UserId userId,
      Plan plan,
      SubscriptionStatus status,
      String stripeCustomerId,
      String stripeSubscriptionId,
      Instant currentPeriodEnd,
      boolean cancelAtPeriodEnd,
      Instant createdAt,
      Instant updatedAt) {
    return new Subscription(
        userId,
        plan,
        status,
        stripeCustomerId,
        stripeSubscriptionId,
        currentPeriodEnd,
        cancelAtPeriodEnd,
        createdAt,
        updatedAt);
  }

  /** Moves the account onto a new plan (after a successful Stripe Checkout, or an admin change). */
  public void changePlan(Plan newPlan, SubscriptionStatus newStatus, Instant now) {
    this.plan = Objects.requireNonNull(newPlan, "newPlan");
    this.status = Objects.requireNonNull(newStatus, "newStatus");
    this.updatedAt = now;
  }

  /** Records the Stripe customer/subscription linkage and the current paid period end. */
  public void linkStripe(
      String customerId, String subscriptionId, Instant currentPeriodEnd, Instant now) {
    this.stripeCustomerId = customerId;
    this.stripeSubscriptionId = subscriptionId;
    this.currentPeriodEnd = currentPeriodEnd;
    this.updatedAt = now;
  }

  public void markCancelAtPeriodEnd(boolean value, Instant now) {
    this.cancelAtPeriodEnd = value;
    this.updatedAt = now;
  }

  /**
   * Applies the authoritative state from a Stripe {@code customer.subscription.*} webhook: the plan
   * the active price maps to, the lifecycle status, the Stripe subscription id, the paid-through
   * date, and whether it's set to cancel at period end. The Stripe customer id is left untouched
   * (it was bound at checkout and never changes for the account).
   */
  public void syncFromStripe(
      Plan newPlan,
      SubscriptionStatus newStatus,
      String subscriptionId,
      Instant currentPeriodEnd,
      boolean cancelAtPeriodEnd,
      Instant now) {
    this.plan = Objects.requireNonNull(newPlan, "newPlan");
    this.status = Objects.requireNonNull(newStatus, "newStatus");
    this.stripeSubscriptionId = subscriptionId;
    this.currentPeriodEnd = currentPeriodEnd;
    this.cancelAtPeriodEnd = cancelAtPeriodEnd;
    this.updatedAt = now;
  }

  public UserId userId() {
    return userId;
  }

  public Plan plan() {
    return plan;
  }

  public SubscriptionStatus status() {
    return status;
  }

  public Optional<String> stripeCustomerId() {
    return Optional.ofNullable(stripeCustomerId);
  }

  public Optional<String> stripeSubscriptionId() {
    return Optional.ofNullable(stripeSubscriptionId);
  }

  public Optional<Instant> currentPeriodEnd() {
    return Optional.ofNullable(currentPeriodEnd);
  }

  public boolean cancelAtPeriodEnd() {
    return cancelAtPeriodEnd;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant updatedAt() {
    return updatedAt;
  }
}
