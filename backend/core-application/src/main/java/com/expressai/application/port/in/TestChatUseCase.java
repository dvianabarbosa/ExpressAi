package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/**
 * The owner talks to their assistant from the dashboard as a customer would (spec
 * assistant-test-chat). Stateless: the transcript lives in the owner's browser and arrives with
 * every message; nothing is persisted and no tool has a real effect.
 */
public interface TestChatUseCase {

  /** Most recent prior messages the model sees; older ones are dropped. */
  int MAX_HISTORY = 20;
  /** Longest accepted new message, and the cap each prior message is truncated to. */
  int MAX_MESSAGE_CHARS = 2_000;

  Result reply(Command command);

  enum Role { CUSTOMER, ASSISTANT }

  record Turn(Role role, String text) {
    public Turn {
      Objects.requireNonNull(role, "role");
      text = text == null ? "" : text;
    }
  }

  record Command(UserId ownerId, BotId botId, List<Turn> history, String message,
      String proposalId) {
    public Command(UserId ownerId, BotId botId, List<Turn> history, String message) {
      this(ownerId, botId, history, message, null);
    }

    public Command {
      Objects.requireNonNull(ownerId, "ownerId");
      Objects.requireNonNull(botId, "botId");
      history = history == null ? List.of() : List.copyOf(history);
    }
  }

  sealed interface Result permits Replied, RateLimited, SpendCapReached, Unavailable {}

  record Replied(String reply) implements Result {}

  record RateLimited(long retryAfterSeconds) implements Result {}

  record SpendCapReached() implements Result {}

  /** The model call failed (provider down, timeout, bad response); nothing was charged twice. */
  record Unavailable() implements Result {}
}
