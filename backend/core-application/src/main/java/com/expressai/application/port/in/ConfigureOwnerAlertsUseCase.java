package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Owner-facing configuration of conversation alerts. Its own use case, like vacation mode,
 *  because {@link UpdateBotSettingsUseCase} wipes conversation history on save. */
public interface ConfigureOwnerAlertsUseCase {

  Bot configure(Command command);

  /** {@code scope} is one of ALL / NEW_ONLY / HANDOFF_ONLY (case-insensitive); null or blank
   *  keeps the bot's current scope. {@code enabled} is a boxed Boolean on purpose: null keeps the
   *  bot's current value, so a partial save (the automation form posting only {@code scope})
   *  cannot silently switch the whole feature off. */
  record Command(UserId requesterId, BotId botId, Boolean enabled, String scope) {
    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
