package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/**
 * Keeps the dashboard bot avatar and the WhatsApp Business profile photo of the connected number
 * in sync, in either direction. Both operations require the bot to have a connected WhatsApp
 * number (a {@code phone_number_id}).
 */
public interface SyncBotAvatarUseCase {

  /** Replaces the bot avatar with the number's current WhatsApp profile photo and saves the bot. */
  Bot importFromWhatsapp(Command command);

  /** Sets the number's WhatsApp profile photo from the bot's saved avatar. */
  void pushToWhatsapp(Command command);

  record Command(UserId ownerId, BotId botId) {

    public Command {
      Objects.requireNonNull(ownerId, "ownerId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
