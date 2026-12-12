package com.expressai.domain.entity;

import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.enums.MessageMediaType;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * A single utterance inside a {@link Conversation}. Immutable once created — messages are
 * append-only. The {@code deliveryStatus} / {@code wabaMessageId} pair is meaningful for
 * outbound (ASSISTANT) messages: the wamid links the row to Meta's {@code statuses} webhook
 * stream so we can upgrade the status from SENT → DELIVERED → READ as acks arrive.
 *
 * <p>A message may carry a media attachment (an inbound photo/document from the customer, or an
 * operator's manual-reply attachment). {@code content} then holds the caption or a bracketed
 * placeholder — it never goes blank — and {@code mediaStorageKey} points at our own object-store
 * copy (WhatsApp's download URLs expire, so we keep the bytes ourselves).
 */
public final class Message {

  private final MessageId id;
  private final ConversationId conversationId;
  private final MessageRole role;
  private final String content;
  private final Instant createdAt;
  private final boolean manualReply;
  private final MessageDeliveryStatus deliveryStatus;
  private final String wabaMessageId;
  private final String failureReason;
  private final MessageMediaType mediaType;
  private final String mediaMimeType;
  private final String mediaFilename;
  private final String mediaStorageKey;
  private MessageOrigin origin;
  private ActionCard actionCard;

  private Message(
      MessageId id,
      ConversationId conversationId,
      MessageRole role,
      String content,
      Instant createdAt,
      boolean manualReply,
      MessageDeliveryStatus deliveryStatus,
      String wabaMessageId,
      String failureReason,
      MessageMediaType mediaType,
      String mediaMimeType,
      String mediaFilename,
      String mediaStorageKey) {
    this.id = Objects.requireNonNull(id, "id");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.role = Objects.requireNonNull(role, "role");
    if (content == null || content.isBlank()) {
      throw new IllegalArgumentException("message content must not be blank");
    }
    this.content = content;
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.manualReply = manualReply;
    this.deliveryStatus = Objects.requireNonNull(deliveryStatus, "deliveryStatus");
    this.wabaMessageId = wabaMessageId;
    this.failureReason = (failureReason == null || failureReason.isBlank()) ? null : failureReason;
    this.mediaType = mediaType;
    this.mediaMimeType = blankToNull(mediaMimeType);
    this.mediaFilename = blankToNull(mediaFilename);
    this.mediaStorageKey = blankToNull(mediaStorageKey);
  }

  public static Message of(
      MessageId id, ConversationId conversationId, MessageRole role, String content, Instant createdAt) {
    return new Message(id, conversationId, role, content, createdAt, false,
        MessageDeliveryStatus.SENT, null, null, null, null, null, null);
  }

  public static Message of(
      MessageId id,
      ConversationId conversationId,
      MessageRole role,
      String content,
      Instant createdAt,
      boolean manualReply) {
    return new Message(id, conversationId, role, content, createdAt, manualReply,
        MessageDeliveryStatus.SENT, null, null, null, null, null, null);
  }

  /** A message carrying a media attachment. {@code content} is the caption (or a placeholder such
   *  as "[Imagen]"); {@code mediaStorageKey} may be null when archiving the bytes failed — the
   *  bubble still renders, just without a preview. */
  public static Message withMedia(
      MessageId id,
      ConversationId conversationId,
      MessageRole role,
      String content,
      Instant createdAt,
      boolean manualReply,
      MessageMediaType mediaType,
      String mediaMimeType,
      String mediaFilename,
      String mediaStorageKey) {
    Objects.requireNonNull(mediaType, "mediaType");
    return new Message(id, conversationId, role, content, createdAt, manualReply,
        MessageDeliveryStatus.SENT, null, null, mediaType, mediaMimeType, mediaFilename,
        mediaStorageKey);
  }

  /** Repository-only factory used when rebuilding a persisted row with full state. */
  public static Message rehydrate(
      MessageId id,
      ConversationId conversationId,
      MessageRole role,
      String content,
      Instant createdAt,
      boolean manualReply,
      MessageDeliveryStatus deliveryStatus,
      String wabaMessageId,
      String failureReason,
      MessageMediaType mediaType,
      String mediaMimeType,
      String mediaFilename,
      String mediaStorageKey) {
    return new Message(
        id, conversationId, role, content, createdAt, manualReply, deliveryStatus, wabaMessageId,
        failureReason, mediaType, mediaMimeType, mediaFilename, mediaStorageKey);
  }

  /** A copy of this message marked with {@code origin}; null leaves it an ordinary message. */
  public Message withOrigin(MessageOrigin origin) {
    Message copy = new Message(id, conversationId, role, content, createdAt, manualReply,
        deliveryStatus, wabaMessageId, failureReason, mediaType, mediaMimeType, mediaFilename,
        mediaStorageKey);
    copy.origin = origin;
    copy.actionCard = actionCard;
    return copy;
  }

  /** A copy of this message carrying {@code card}; null leaves it a plain message. */
  public Message withActionCard(ActionCard card) {
    Message copy = withOrigin(origin);
    copy.actionCard = card;
    return copy;
  }

  public Optional<MessageOrigin> origin() { return Optional.ofNullable(origin); }
  public Optional<ActionCard> actionCard() { return Optional.ofNullable(actionCard); }

  private static String blankToNull(String value) {
    return (value == null || value.isBlank()) ? null : value;
  }

  public MessageId id() { return id; }
  public ConversationId conversationId() { return conversationId; }
  public MessageRole role() { return role; }
  public String content() { return content; }
  public Instant createdAt() { return createdAt; }
  public boolean manualReply() { return manualReply; }
  public MessageDeliveryStatus deliveryStatus() { return deliveryStatus; }
  public Optional<String> wabaMessageId() { return Optional.ofNullable(wabaMessageId); }
  /** Why a {@code FAILED} send failed, as reported by Meta (e.g. "outside 24h window"), if known. */
  public Optional<String> failureReason() { return Optional.ofNullable(failureReason); }
  public Optional<MessageMediaType> mediaType() { return Optional.ofNullable(mediaType); }
  public Optional<String> mediaMimeType() { return Optional.ofNullable(mediaMimeType); }
  public Optional<String> mediaFilename() { return Optional.ofNullable(mediaFilename); }
  public Optional<String> mediaStorageKey() { return Optional.ofNullable(mediaStorageKey); }
  public boolean hasMedia() { return mediaType != null; }
}
