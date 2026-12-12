package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Objects;

/** One customer-activity event queued for the owner's admin thread (spec
 *  2026-09-01-owner-conversation-alerts). Immutable: the only state that changes after the write
 *  is the claim ({@code notifiedAt}) and its {@code outcome}, both set through the repository's
 *  conditional updates, never through this record. {@code contactLabel}, {@code orderCount} and
 *  {@code previousVisitAt} are snapshots taken when the event was written. */
public record OwnerConversationEvent(
    String id,
    BotId botId,
    ConversationId conversationId,
    Kind kind,
    String contactLabel,
    String snippet,
    int orderCount,
    Instant previousVisitAt,
    Instant occurredAt,
    Instant notifiedAt,
    Outcome outcome) {

  /** {@code MUTED_CONTACT} (spec 2026-09-09): a muted contact wrote; the bot stayed silent. */
  public enum Kind { NEW_CUSTOMER, RETURNING, HANDOFF, MUTED_CONTACT }

  public enum Outcome { SENT, FAILED, EXPIRED }

  public OwnerConversationEvent {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(botId, "botId");
    Objects.requireNonNull(conversationId, "conversationId");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(contactLabel, "contactLabel");
    Objects.requireNonNull(snippet, "snippet");
    Objects.requireNonNull(occurredAt, "occurredAt");
    orderCount = Math.max(0, orderCount);
  }

  /** Convenience for a freshly written, unclaimed event. */
  public static OwnerConversationEvent pending(
      String id, BotId botId, ConversationId conversationId, Kind kind, String contactLabel,
      String snippet, int orderCount, Instant previousVisitAt, Instant occurredAt) {
    return new OwnerConversationEvent(id, botId, conversationId, kind, contactLabel, snippet,
        orderCount, previousVisitAt, occurredAt, null, null);
  }

  public boolean isPending() { return notifiedAt == null; }
}
