package com.expressai.persistence.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Row of {@code stripe_connected_accounts} — one per user. PK is {@link #userId} (one Stripe
 * account per user); {@link #stripeAccountId} is unique so we can resolve Connect-account events
 * back to the originating user.
 */
@Entity
@Table(name = "stripe_connected_accounts")
public class StripeConnectedAccountJpaEntity {

  @Id
  @Column(name = "user_id", nullable = false, updatable = false)
  private String userId;

  @Column(name = "stripe_account_id", nullable = false, unique = true, length = 191)
  private String stripeAccountId;

  @Column(name = "scope", nullable = false, length = 64)
  private String scope;

  @Column(name = "livemode", nullable = false)
  private boolean livemode;

  @Column(name = "connected_at", nullable = false)
  private Instant connectedAt;

  @Column(name = "deauthorized_at")
  private Instant deauthorizedAt;

  protected StripeConnectedAccountJpaEntity() {}

  public StripeConnectedAccountJpaEntity(String userId) {
    this.userId = userId;
  }

  public String getUserId() { return userId; }
  public String getStripeAccountId() { return stripeAccountId; }
  public String getScope() { return scope; }
  public boolean isLivemode() { return livemode; }
  public Instant getConnectedAt() { return connectedAt; }
  public Instant getDeauthorizedAt() { return deauthorizedAt; }

  public void setStripeAccountId(String v) { this.stripeAccountId = v; }
  public void setScope(String v) { this.scope = v; }
  public void setLivemode(boolean v) { this.livemode = v; }
  public void setConnectedAt(Instant v) { this.connectedAt = v; }
  public void setDeauthorizedAt(Instant v) { this.deauthorizedAt = v; }
}
