package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.BroadcastRecipientId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A recorded "send announcement" campaign: one approved WhatsApp template, with the operator's
 * variable values, dispatched on demand to a chosen subset of the bot's contacts. Unlike the
 * out-of-band Graph API blast, each send is persisted (as a {@link Message} in the contact's
 * thread) and delivery-tracked here through its {@link BroadcastRecipient}s, so the operator can
 * later see who received and read it.
 */
public final class Broadcast {

  private final BroadcastId id;
  private final BotId botId;
  private final String templateName;
  private final String language;
  private final List<String> headerParams;
  private final List<String> bodyParams;
  private final Instant createdAt;
  private final List<BroadcastRecipient> recipients = new ArrayList<>();

  private Broadcast(
      BroadcastId id,
      BotId botId,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    if (templateName == null || templateName.isBlank()) {
      throw new IllegalArgumentException("templateName must not be blank");
    }
    if (language == null || language.isBlank()) {
      throw new IllegalArgumentException("language must not be blank");
    }
    this.templateName = templateName;
    this.language = language;
    this.headerParams = List.copyOf(headerParams == null ? List.of() : headerParams);
    this.bodyParams = List.copyOf(bodyParams == null ? List.of() : bodyParams);
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  public static Broadcast create(
      BroadcastId id,
      BotId botId,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      Instant now) {
    return new Broadcast(id, botId, templateName, language, headerParams, bodyParams, now);
  }

  /** Factory used by repositories to rebuild a persisted campaign with its recipients. */
  public static Broadcast rehydrate(
      BroadcastId id,
      BotId botId,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      Instant createdAt,
      List<BroadcastRecipient> recipients) {
    Broadcast b = new Broadcast(id, botId, templateName, language, headerParams, bodyParams, createdAt);
    b.recipients.addAll(Objects.requireNonNull(recipients, "recipients"));
    return b;
  }

  /** Queues a contact for this announcement and returns the new recipient row. */
  public BroadcastRecipient addRecipient(
      BroadcastRecipientId recipientId,
      ConversationId conversationId,
      WhatsappJid jid,
      MessageId messageId,
      Instant now) {
    BroadcastRecipient recipient =
        BroadcastRecipient.create(recipientId, id, conversationId, jid, messageId, now);
    recipients.add(recipient);
    return recipient;
  }

  /** Per-status counts across all recipients — drives the report header. */
  public Totals totals() {
    int sent = 0;
    int delivered = 0;
    int read = 0;
    int failed = 0;
    for (BroadcastRecipient r : recipients) {
      switch (r.status()) {
        case SENT -> sent++;
        case DELIVERED -> delivered++;
        case READ -> read++;
        case FAILED -> failed++;
      }
    }
    return new Totals(recipients.size(), sent, delivered, read, failed);
  }

  public BroadcastId id() { return id; }
  public BotId botId() { return botId; }
  public String templateName() { return templateName; }
  public String language() { return language; }
  public List<String> headerParams() { return List.copyOf(headerParams); }
  public List<String> bodyParams() { return List.copyOf(bodyParams); }
  public Instant createdAt() { return createdAt; }
  public List<BroadcastRecipient> recipients() { return List.copyOf(recipients); }

  /** @param total recipients queued; the rest count recipients currently in each status. */
  public record Totals(int total, int sent, int delivered, int read, int failed) {}
}
