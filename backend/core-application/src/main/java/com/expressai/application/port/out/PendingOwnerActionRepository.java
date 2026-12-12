package com.expressai.application.port.out;

import com.expressai.domain.entity.PendingOwnerAction;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Optional;

/** Persistence for gated owner-agent actions awaiting YES: one live row per conversation,
 *  replaced on each new gated tool call. */
public interface PendingOwnerActionRepository {

  /** Inserts or replaces the conversation's pending action. */
  void put(PendingOwnerAction action);

  /** The conversation's unexpired pending action, if any. */
  Optional<PendingOwnerAction> findActiveByConversation(ConversationId id, Instant now);

  /** The conversation's pending action whether or not it has expired. Lets a new staging
   *  record what became of the one it displaces — superseded, or quietly expired — instead of
   *  overwriting it without trace. */
  Optional<PendingOwnerAction> findAnyByConversation(ConversationId id);

  void delete(ConversationId id);
}
