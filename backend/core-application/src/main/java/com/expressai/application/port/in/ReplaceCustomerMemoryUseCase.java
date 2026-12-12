package com.expressai.application.port.in;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/** Owner action: replaces everything the bot remembers about one customer with the list the
 *  owner edited in the dashboard (spec 2026-09-07 §6). Replace semantics — a small list edited in
 *  place is simpler as a whole than as per-fact patches. A human typed these, so over-cap input
 *  is rejected, not truncated; a blank value drops the entry. Never bumps the thread's
 *  {@code updatedAt}: editing is not customer activity. */
public interface ReplaceCustomerMemoryUseCase {

  Conversation replace(Command command);

  record Entry(String key, String value) {}

  record Command(UserId requesterId, ConversationId conversationId, List<Entry> facts) {
    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
      facts = facts == null ? List.of() : List.copyOf(facts);
    }
  }
}
