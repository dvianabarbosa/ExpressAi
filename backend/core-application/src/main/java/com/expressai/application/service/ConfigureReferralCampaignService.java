package com.expressai.application.service;

import com.expressai.application.port.in.ConfigureReferralCampaignUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ConfigureReferralCampaignService implements ConfigureReferralCampaignUseCase {

  private final BotRepository bots;
  private final Clock clock;

  public ConfigureReferralCampaignService(BotRepository bots, Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Bot configure(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    bot.configureReferralCampaign(command.settings(), clock.now());
    return bots.save(bot);
  }
}
