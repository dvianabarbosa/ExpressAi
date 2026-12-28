package com.expressai.domain.entity;

import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Objects;

/** The owner thread's ledger. Only a settled outcome proves whether the action ran. */
public record OwnerActionRecord(
    String id,
    ConversationId conversationId,
    String tool,
    String summary,
    Status status,
    String detail,
    Instant settledAt,
    Actor actor,
    ConversationId targetConversationId) {

  /** Who caused the action: the owner (asked for or approved it) or the supervisor on its own. */
  public enum Actor { OWNER, SUPERVISOR }

  /** An owner-caused record, which is every writer but the supervisor's levers. */
  public OwnerActionRecord(String id, ConversationId conversationId, String tool, String summary,
      Status status, String detail, Instant settledAt) {
    this(id, conversationId, tool, summary, status, detail, settledAt, Actor.OWNER, null);
  }

  public OwnerActionRecord(String id, ConversationId conversationId, String tool, String summary,
      Status status, String detail, Instant settledAt, Actor actor) {
    this(id, conversationId, tool, summary, status, detail, settledAt, actor, null);
  }

  /** Pending proposals live in assistant_proposals until decided. */
  public enum Status {
    EXECUTED,
    CANCELLED,
    /** Historical entries from the former single-action store. */
    SUPERSEDED,
    UNKNOWN,
    EXPIRED;

    /** True when the action had an effect outside the chat. The distinction the owner actually
     *  cares about, and the one the agent kept getting wrong. */
    public boolean ran() {
      return this == EXECUTED;
    }
  }

  public OwnerActionRecord {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(conversationId, "conversationId");
    if (tool == null || tool.isBlank()) {
      throw new IllegalArgumentException("tool must not be blank");
    }
    summary = Objects.requireNonNull(summary, "summary");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(settledAt, "settledAt");
    Objects.requireNonNull(actor, "actor");
  }
}
