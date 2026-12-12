package com.expressai.application.service;

import com.expressai.application.port.in.PublishInstagramPostUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class PublishInstagramPostService implements PublishInstagramPostUseCase {

  private final BotRepository bots;
  private final InstagramGateway instagram;

  public PublishInstagramPostService(BotRepository bots, InstagramGateway instagram) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.instagram = Objects.requireNonNull(instagram, "instagram");
  }

  @Override
  public String publish(Command command) {
    Bot bot =
        bots.findById(command.botId()).orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    if (!bot.hasCapability(Bot.CAPABILITY_INSTAGRAM)) {
      throw new CapabilityNotProvisionedException(command.botId(), Bot.CAPABILITY_INSTAGRAM);
    }
    String accessToken =
        bot.instagramAccessToken()
            .orElseThrow(() -> new IllegalStateException("no instagram account connected"));
    if (command.imageUrls().size() == 1) {
      return instagram.publishImage(accessToken, command.imageUrls().get(0), command.caption());
    }
    return instagram.publishCarousel(accessToken, command.imageUrls(), command.caption());
  }
}
