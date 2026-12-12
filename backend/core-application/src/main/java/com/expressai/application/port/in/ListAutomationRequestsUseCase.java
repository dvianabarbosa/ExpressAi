package com.expressai.application.port.in;

import com.expressai.domain.entity.AutomationRequest;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/** Lists a bot's new-automation requests (newest first) for its owner. */
public interface ListAutomationRequestsUseCase {

  List<AutomationRequest> list(Command command);

  record Command(UserId requesterId, BotId botId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
