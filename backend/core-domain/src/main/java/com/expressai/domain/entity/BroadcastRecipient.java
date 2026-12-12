package com.expressai.domain.entity;

import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.BroadcastRecipientId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * One recipient of a {@link Broadcast} announcement. Mirrors the delivery lifecycle of the
 * underlying {@link Message} sent to the contact (SENT → DELIVERED → READ, or FAILED), but
 * denormalized onto its own row so the campaign report reads with a single
 * {@code WHERE broadcast_id = ?} and survives a conversation-history wipe.
 */
public final class BroadcastRecipient {

  private final BroadcastRecipientId id;
  private final BroadcastId broadcastId;
  private final ConversationId conversationId;
  private final WhatsappJid jid;
  private final MessageId messageId;
  private final Instant createdAt;
  private String wabaMessageId;
  private MessageDeliveryStatus status;
  private String failureReason;

  private BroadcastRecipient(
      BroadcastRecipientId id,
      BroadcastId broadcastId,
      ConversationId conversationId,
      WhatsappJid jid,
      MessageId messageId,
      Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.broadcastId = Objects.requireNonNull(broadcastId, "broadcastId");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.jid = Objects.requireNonNull(jid, "jid");
    this.messageId = Objects.requireNonNull(messageId, "messageId");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.status = MessageDeliveryStatus.SENT;
  }

  /** A freshly-queued recipient, before the gateway returns a wamid. */
  static BroadcastRecipient create(
      BroadcastRecipientId id,
      BroadcastId broadcastId,
      ConversationId conversationId,
      WhatsappJid jid,
      MessageId messageId,
      Instant now) {
    return new BroadcastRecipient(id, broadcastId, conversationId, jid, messageId, now);
  }

  /** Factory used by repositories to rebuild a persisted recipient. */
  public static BroadcastRecipient rehydrate(
      BroadcastRecipientId id,
      BroadcastId broadcastId,
      ConversationId conversationId,
      WhatsappJid jid,
      MessageId messageId,
      Instant createdAt,
      String wabaMessageId,
      MessageDeliveryStatus status,
      String failureReason) {
    BroadcastRecipient r =
        new BroadcastRecipient(id, broadcastId, conversationId, jid, messageId, createdAt);
    r.wabaMessageId = wabaMessageId;
    r.status = status == null ? MessageDeliveryStatus.SENT : status;
    r.failureReason = failureReason;
    return r;
  }

  public void attachWabaMessageId(String wamid) {
    if (wamid != null && !wamid.isBlank()) {
      this.wabaMessageId = wamid;
    }
  }

  public void markFailed(String reason) {
    this.status = MessageDeliveryStatus.FAILED;
    if (reason != null && !reason.isBlank()) {
      this.failureReason = reason;
    }
  }

  public BroadcastRecipientId id() { return id; }
  public BroadcastId broadcastId() { return broadcastId; }
  public ConversationId conversationId() { return conversationId; }
  public WhatsappJid jid() { return jid; }
  public MessageId messageId() { return messageId; }
  public Instant createdAt() { return createdAt; }
  public Optional<String> wabaMessageId() { return Optional.ofNullable(wabaMessageId); }
  public MessageDeliveryStatus status() { return status; }
  public Optional<String> failureReason() { return Optional.ofNullable(failureReason); }
}
