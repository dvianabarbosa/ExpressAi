package com.expressai.application.port.out;

import com.expressai.domain.entity.AutomationRequest;
import com.expressai.domain.id.BotId;
import java.util.List;

public interface AutomationRequestRepository {
  AutomationRequest save(AutomationRequest request);

  /** A bot's requests, newest first. */
  List<AutomationRequest> findByBot(BotId botId);
}
