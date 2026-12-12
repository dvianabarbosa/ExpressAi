package com.expressai.application.service;

import com.expressai.application.port.in.DeleteBotUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class DeleteBotService implements DeleteBotUseCase {

  private final BotRepository bots;

  public DeleteBotService(BotRepository bots) {
    this.bots = bots;
  }

  @Override
  public void delete(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    // Note: WABA phone numbers live in Meta Business Manager and are not deleted by us.
    // Removing the bot just unbinds it locally — the operator can re-attach the number
    // to a new bot, or release it from Meta directly.
    bots.delete(command.botId());
  }
}
