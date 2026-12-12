package com.expressai.persistence.payment;

import com.expressai.domain.enums.PaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Row of the {@code payments} table — one per Stripe checkout attempt. {@link #id} is sent to
 * Stripe as {@code client_reference_id}, so the webhook handler resolves the originating
 * conversation in O(1).
 */
@Entity
@Table(name = "payments")
public class PaymentJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "bot_asset_id")
  private String botAssetId;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "owner_user_id", nullable = false)
  private String ownerUserId;

  @Column(name = "stripe_account_id", nullable = false, length = 191)
  private String stripeAccountId;

  @Column(name = "stripe_checkout_session_id", length = 191)
  private String stripeCheckoutSessionId;

  @Column(name = "stripe_checkout_url", columnDefinition = "TEXT")
  private String stripeCheckoutUrl;

  @Column(name = "stripe_payment_intent_id", length = 191)
  private String stripePaymentIntentId;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 32)
  private PaymentStatus status;

  @Column(name = "amount_minor")
  private Long amountMinor;

  @Column(name = "currency", length = 3)
  private String currency;

  @Column(name = "daily_order_pledge_id")
  private String dailyOrderPledgeId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "completed_at")
  private Instant completedAt;

  protected PaymentJpaEntity() {}

  public PaymentJpaEntity(
      String id,
      String botId,
      String botAssetId,
      String conversationId,
      String ownerUserId,
      String stripeAccountId,
      PaymentStatus status,
      Instant createdAt) {
    this.id = id;
    this.botId = botId;
    this.botAssetId = botAssetId;
    this.conversationId = conversationId;
    this.ownerUserId = ownerUserId;
    this.stripeAccountId = stripeAccountId;
    this.status = status;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getBotAssetId() { return botAssetId; }
  public String getConversationId() { return conversationId; }
  public String getOwnerUserId() { return ownerUserId; }
  public String getStripeAccountId() { return stripeAccountId; }
  public String getStripeCheckoutSessionId() { return stripeCheckoutSessionId; }
  public String getStripeCheckoutUrl() { return stripeCheckoutUrl; }
  public String getStripePaymentIntentId() { return stripePaymentIntentId; }
  public PaymentStatus getStatus() { return status; }
  public Long getAmountMinor() { return amountMinor; }
  public String getCurrency() { return currency; }
  public String getDailyOrderPledgeId() { return dailyOrderPledgeId; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getCompletedAt() { return completedAt; }

  public void setStripeCheckoutSessionId(String v) { this.stripeCheckoutSessionId = v; }
  public void setStripeCheckoutUrl(String v) { this.stripeCheckoutUrl = v; }
  public void setStripePaymentIntentId(String v) { this.stripePaymentIntentId = v; }
  public void setStatus(PaymentStatus v) { this.status = v; }
  public void setAmountMinor(Long v) { this.amountMinor = v; }
  public void setCurrency(String v) { this.currency = v; }
  public void setDailyOrderPledgeId(String v) { this.dailyOrderPledgeId = v; }
  public void setCompletedAt(Instant v) { this.completedAt = v; }
}
