package com.expressai.domain.entity;

import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Objects;

/** What actually became of one gated owner-agent action — the thread's ledger entry.
 *
 *  <p>It exists because the agent's own messages are not evidence. A staged action leaves the
 *  agent's "reply SÍ" prose in the thread whether it ran or not, so without a record written by
 *  the code that settled it, a later turn can only infer the outcome from how the conversation
 *  reads. In prod on 2026-08-30 it inferred both answers to the same question, alternating
 *  "email enviado" and "no se ha enviado nada" across turns. Every entry here is written by the
 *  path that actually did the thing (spec 2026-08-29-owner-admin-agent §5). */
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

  /** Every way a staged action can end. There is no PENDING: a live gate is the row in
   *  {@code pending_owner_actions}, and this ledger records only settled outcomes. */
  public enum Status {
    /** The owner's exact YES fired it and it ran. {@code detail} carries what came back. */
    EXECUTED,
    /** The owner replied anything else, which voids it. Nothing ran. */
    CANCELLED,
    /** A newer gated action replaced it before the owner answered. Nothing ran. */
    SUPERSEDED,
    /** Its 10 minutes elapsed with no answer. Nothing ran. */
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
