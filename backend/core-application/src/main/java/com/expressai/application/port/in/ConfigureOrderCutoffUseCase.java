package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Owner-facing configuration for the bot's same-day order cutoff. Distinct from
 *  {@link UpdateBotSettingsUseCase} because that one clears all conversation history on save —
 *  irrelevant and destructive for a schedule tweak. */
public interface ConfigureOrderCutoffUseCase {

  Bot configure(Command command);

  record Command(
      UserId requesterId,
      BotId botId,
      boolean enabled,
      Integer hour,
      Integer minute,
      String timezone) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
