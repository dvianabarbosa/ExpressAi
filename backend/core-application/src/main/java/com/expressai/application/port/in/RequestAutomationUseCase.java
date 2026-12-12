package com.expressai.application.port.in;

import com.expressai.domain.entity.AutomationRequest;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Files an owner's request for a new automation on one of their bots. */
public interface RequestAutomationUseCase {

  AutomationRequest request(Command command);

  record Command(UserId requesterId, BotId botId, String description) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      if (description == null || description.isBlank()) {
        throw new IllegalArgumentException("description must not be blank");
      }
    }
  }
}
