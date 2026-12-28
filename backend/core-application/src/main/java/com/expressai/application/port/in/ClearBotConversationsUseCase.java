package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Deletes every conversation (and its messages) belonging to a bot owned by the requester.
 *  Triggered explicitly by the owner — not as a side effect of editing bot settings. */
public interface ClearBotConversationsUseCase {

  void clear(Command command);

  /** Keep the approving owner threads and their ledger. Caller holds the bot transaction. */
  void clearCustomers(Command command, java.util.List<String> expectedVersions);

  record Command(UserId requesterId, BotId botId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
