package com.expressai.application.service;

import com.expressai.application.port.in.ListAutomationRequestsUseCase;
import com.expressai.application.port.out.AutomationRequestRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.domain.entity.AutomationRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Lists a bot's new-automation requests for its owner. */
@Service
public final class ListAutomationRequestsService implements ListAutomationRequestsUseCase {

  private final BotRepository bots;
  private final AutomationRequestRepository requests;

  public ListAutomationRequestsService(BotRepository bots, AutomationRequestRepository requests) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.requests = Objects.requireNonNull(requests, "requests");
  }

  @Override
  public List<AutomationRequest> list(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    return requests.findByBot(bot.id());
  }
}
