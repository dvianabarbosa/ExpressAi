package com.expressai.domain.entity;

import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.VoiceOrderId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * The idempotency ledger for one voice-ordering attempt. {@code clientOrderId} is the voice
 * agent's own key — generated once per order attempt and resent unchanged on any retry — and is
 * unique per row. Two-phase by design: a row is first {@link #reserve reserved} (claims the key
 * before Stripe is ever touched, so a losing concurrent claim can be turned away before it mints
 * a second checkout) and later {@link #complete completed} once the checkout and WhatsApp send
 * have actually happened. A reservation that never completes (the owning request crashed or the
 * checkout was refused) is expected to be deleted by the caller rather than left to dangle — see
 * {@code PlaceVoiceOrderService}.
 */
public final class VoiceOrder {

  private final VoiceOrderId id;
  private final String clientOrderId;
  private final ConversationId conversationId;
  /** A stable digest of <em>what was ordered</em> (lines, fulfilment, note) — deliberately
   *  independent of {@code clientOrderId}, which only identifies one attempt. It exists for the
   *  case {@code clientOrderId} structurally cannot cover: the agent gave up on an order it
   *  believes failed (a 120s poll timeout, a reconnect) and re-places it under a brand-new key.
   *  Two rows for the same conversation and the same fingerprint minutes apart are that, not two
   *  genuine orders — see {@code PlaceVoiceOrderService}. */
  private String orderFingerprint;
  private String paymentId;
  private Integer itemCount;
  private Long totalMinor;
  private String currency;
  private Boolean sentToWhatsapp;
  private final Instant createdAt;
  private Instant completedAt;

  private VoiceOrder(
      VoiceOrderId id, String clientOrderId, ConversationId conversationId, Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.clientOrderId = requireNonBlank(clientOrderId, "clientOrderId");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  /** Claims {@code clientOrderId} before any external side effect happens. */
  public static VoiceOrder reserve(
      VoiceOrderId id, String clientOrderId, ConversationId conversationId, Instant now) {
    return new VoiceOrder(id, clientOrderId, conversationId, now);
  }

  /** As {@link #reserve}, additionally stamping the order's content fingerprint. */
  public static VoiceOrder reserve(
      VoiceOrderId id, String clientOrderId, ConversationId conversationId,
      String orderFingerprint, Instant now) {
    VoiceOrder order = new VoiceOrder(id, clientOrderId, conversationId, now);
    order.orderFingerprint = orderFingerprint;
    return order;
  }

  /** Repository-only factory: rebuilds a previously persisted row, complete or not. */
  public static VoiceOrder rehydrate(
      VoiceOrderId id,
      String clientOrderId,
      ConversationId conversationId,
      String paymentId,
      Integer itemCount,
      Long totalMinor,
      String currency,
      Boolean sentToWhatsapp,
      Instant createdAt,
      Instant completedAt) {
    VoiceOrder order = new VoiceOrder(id, clientOrderId, conversationId, createdAt);
    order.paymentId = paymentId;
    order.itemCount = itemCount;
    order.totalMinor = totalMinor;
    order.currency = currency;
    order.sentToWhatsapp = sentToWhatsapp;
    order.completedAt = completedAt;
    return order;
  }

  /** Records the outcome once the checkout and WhatsApp send have actually happened. Idempotent
   *  at the aggregate level only in the sense that the caller is trusted to call this at most
   *  once per reservation — {@code PlaceVoiceOrderService} is the sole caller, and only the
   *  request that won the reservation ever reaches here. */
  public void complete(
      String paymentId, int itemCount, long totalMinor, String currency, boolean sentToWhatsapp,
      Instant now) {
    this.paymentId = requireNonBlank(paymentId, "paymentId");
    this.itemCount = itemCount;
    this.totalMinor = totalMinor;
    this.currency = currency;
    this.sentToWhatsapp = sentToWhatsapp;
    this.completedAt = Objects.requireNonNull(now, "now");
  }

  /** False while the reservation is still in flight (the owning request hasn't finished the
   *  checkout + WhatsApp send yet) — a concurrent racer that finds this must not treat it as a
   *  reusable result; see {@code PlaceVoiceOrderService}. */
  public boolean isComplete() {
    return paymentId != null;
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }

  /** Repository-only setter, kept out of {@link #rehydrate}'s parameter list the same way
   *  {@code Conversation}'s later-added fields are. */
  public void setOrderFingerprint(String orderFingerprint) {
    this.orderFingerprint = orderFingerprint;
  }

  public VoiceOrderId id() { return id; }
  public String clientOrderId() { return clientOrderId; }
  public Optional<String> orderFingerprint() { return Optional.ofNullable(orderFingerprint); }
  public ConversationId conversationId() { return conversationId; }
  public Optional<String> paymentId() { return Optional.ofNullable(paymentId); }
  public Optional<Integer> itemCount() { return Optional.ofNullable(itemCount); }
  public Optional<Long> totalMinor() { return Optional.ofNullable(totalMinor); }
  public Optional<String> currency() { return Optional.ofNullable(currency); }
  public Optional<Boolean> sentToWhatsapp() { return Optional.ofNullable(sentToWhatsapp); }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> completedAt() { return Optional.ofNullable(completedAt); }
}
