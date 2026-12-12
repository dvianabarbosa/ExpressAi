package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** An outbound email sent by the owner admin agent (spec 2026-09-01-owner-mailbox-reading),
 *  tracked so a later reply into the same thread can be surfaced back to the owner. There is
 *  deliberately no body column — only the headers needed to correlate a reply are kept.
 *
 *  <p>{@code messageId} is the {@code Message-ID} the sending gateway assigned, which doubles as
 *  the primary key: a webhook or poller re-delivering the same sent notification lands on the
 *  same row instead of duplicating it. {@link #markReplied} is first-wins — once a reply has
 *  landed, a second (e.g. a follow-up reply, or a re-processed webhook) is a no-op so the
 *  earliest reply is never overwritten by a later one. */
public final class OwnerSentEmail {

  private final String messageId;
  private final BotId botId;
  private final ConversationId conversationId;
  private final String toAddress;
  private final String subject;
  private final Instant sentAt;
  private Instant repliedAt;
  private String replyFrom;
  private String replySubject;
  private Instant notifiedAt;

  public OwnerSentEmail(
      String messageId,
      BotId botId,
      ConversationId conversationId,
      String toAddress,
      String subject,
      Instant sentAt) {
    this(messageId, botId, conversationId, toAddress, subject, sentAt, null, null, null, null);
  }

  private OwnerSentEmail(
      String messageId,
      BotId botId,
      ConversationId conversationId,
      String toAddress,
      String subject,
      Instant sentAt,
      Instant repliedAt,
      String replyFrom,
      String replySubject,
      Instant notifiedAt) {
    if (messageId == null || messageId.isBlank()) {
      throw new IllegalArgumentException("messageId must not be blank");
    }
    this.messageId = messageId;
    this.botId = Objects.requireNonNull(botId, "botId");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.toAddress = Objects.requireNonNull(toAddress, "toAddress");
    this.subject = Objects.requireNonNull(subject, "subject");
    this.sentAt = Objects.requireNonNull(sentAt, "sentAt");
    this.repliedAt = repliedAt;
    this.replyFrom = replyFrom;
    this.replySubject = replySubject;
    this.notifiedAt = notifiedAt;
  }

  /** Rehydration factory for the persistence adapter — bypasses no validation the constructor
   *  doesn't already run, but names the reply/notified fields explicitly since a fresh send
   *  never carries them. */
  public static OwnerSentEmail rehydrate(
      String messageId,
      BotId botId,
      ConversationId conversationId,
      String toAddress,
      String subject,
      Instant sentAt,
      Instant repliedAt,
      String replyFrom,
      String replySubject,
      Instant notifiedAt) {
    return new OwnerSentEmail(
        messageId, botId, conversationId, toAddress, subject, sentAt, repliedAt, replyFrom,
        replySubject, notifiedAt);
  }

  /** Records the first reply into this email's thread. First-wins: once replied, later calls
   *  (a duplicate webhook delivery, a second reply in the same thread) are no-ops so the
   *  earliest reply's evidence is never overwritten. */
  public void markReplied(String replyFrom, String replySubject, Instant at) {
    if (this.repliedAt != null) {
      return;
    }
    this.repliedAt = Objects.requireNonNull(at, "at");
    this.replyFrom = replyFrom;
    this.replySubject = replySubject;
  }

  /** Stamps that the owner has been told about the reply. First-wins: once notified, a later call
   *  (e.g. the worker tick and the ingest flush both observing the same unnotified row before
   *  either persists) is a no-op so the earliest notification's timestamp is never overwritten.
   *  The actual double-send guard against two concurrent persistence layers is
   *  {@code OwnerSentEmailRepository.tryMarkNotified}'s conditional update — this is the matching
   *  in-memory invariant. */
  public void markNotified(Instant at) {
    if (this.notifiedAt != null) {
      return;
    }
    this.notifiedAt = Objects.requireNonNull(at, "at");
  }

  public boolean isReplied() {
    return repliedAt != null;
  }

  public boolean isNotified() {
    return notifiedAt != null;
  }

  public String messageId() {
    return messageId;
  }

  public BotId botId() {
    return botId;
  }

  public ConversationId conversationId() {
    return conversationId;
  }

  public String toAddress() {
    return toAddress;
  }

  public String subject() {
    return subject;
  }

  public Instant sentAt() {
    return sentAt;
  }

  public Optional<Instant> repliedAt() {
    return Optional.ofNullable(repliedAt);
  }

  public Optional<String> replyFrom() {
    return Optional.ofNullable(replyFrom);
  }

  public Optional<String> replySubject() {
    return Optional.ofNullable(replySubject);
  }

  public Optional<Instant> notifiedAt() {
    return Optional.ofNullable(notifiedAt);
  }
}
