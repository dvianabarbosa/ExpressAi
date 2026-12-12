package com.expressai.application.port.out;

import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.id.ConversationId;
import java.util.List;

/** Append-only ledger of settled gated owner-agent actions. Written by whichever path actually
 *  settled the action, read back into every turn's bot context so the agent states what happened
 *  instead of inferring it from its own earlier messages. */
public interface OwnerActionLogRepository {

  void append(OwnerActionRecord record);

  /** The conversation's most recently settled actions, newest first, at most {@code limit}. */
  List<OwnerActionRecord> recentByConversation(ConversationId id, int limit);
}
