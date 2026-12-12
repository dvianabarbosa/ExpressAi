package com.expressai.application.service;

import com.expressai.application.port.in.RequestAutomationUseCase;
import com.expressai.application.port.out.AutomationRequestRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.AutomationRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Files a new-automation request against a bot the caller owns, snapshotting the bot's category so
 *  an accepted request can be offered to the whole vertical. */
@Service
public final class RequestAutomationService implements RequestAutomationUseCase {

  private final BotRepository bots;
  private final AutomationRequestRepository requests;
  private final IdGenerator ids;
  private final Clock clock;

  public RequestAutomationService(
      BotRepository bots, AutomationRequestRepository requests, IdGenerator ids, Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.requests = Objects.requireNonNull(requests, "requests");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public AutomationRequest request(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    return requests.save(AutomationRequest.open(
        ids.newId(),
        bot.id(),
        command.requesterId(),
        bot.category(),
        command.description(),
        clock.now()));
  }
}
