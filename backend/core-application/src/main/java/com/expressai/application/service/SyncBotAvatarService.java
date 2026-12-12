package com.expressai.application.service;

import com.expressai.application.port.in.SyncBotAvatarUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WhatsappBusinessProfileGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class SyncBotAvatarService implements SyncBotAvatarUseCase {

  private final BotRepository bots;
  private final WhatsappBusinessProfileGateway businessProfile;
  private final Clock clock;

  public SyncBotAvatarService(
      BotRepository bots, WhatsappBusinessProfileGateway businessProfile, Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.businessProfile = Objects.requireNonNull(businessProfile, "businessProfile");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Bot importFromWhatsapp(Command command) {
    Bot bot = ownedConnectedBot(command);
    String phoneNumberId = bot.whatsappPhoneNumberId().orElseThrow();
    String dataUrl = businessProfile.fetchProfilePictureDataUrl(phoneNumberId)
        .orElseThrow(() -> new IllegalArgumentException(
            "This WhatsApp number has no profile photo to import"));
    bot.changeAvatar(dataUrl, clock.now());
    return bots.save(bot);
  }

  @Override
  public void pushToWhatsapp(Command command) {
    Bot bot = ownedConnectedBot(command);
    // Meta rejects business-profile writes for coexistence numbers (#100/#200): while the number
    // is linked to the WhatsApp Business app, the profile photo can only be changed in the app.
    if (bot.isCoexistence()) {
      throw new IllegalStateException(
          "This number is linked to the WhatsApp Business app, which owns its profile photo — "
              + "change it in the app on your phone");
    }
    String avatarUrl = bot.avatarUrl().orElseThrow(
        () -> new IllegalArgumentException("The bot has no saved avatar to push"));
    businessProfile.setProfilePicture(bot.whatsappPhoneNumberId().orElseThrow(), avatarUrl);
  }

  private Bot ownedConnectedBot(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.ownerId());
    if (bot.whatsappPhoneNumberId().isEmpty()) {
      throw new IllegalStateException("The bot has no connected WhatsApp number");
    }
    return bot;
  }
}
