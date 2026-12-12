package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.VoiceCallSettings;
import java.util.Objects;

/** Owner-facing configuration for the bot's inbound AI voice-call handling — whether calls are
 *  answered at all, the greeting name, and the human-transfer escalation path. Mirrors
 *  {@link ConfigureOperatingHoursUseCase}; capability enforcement lives on
 *  {@link Bot#configureVoiceCalls}, not here. */
public interface ConfigureVoiceCallsUseCase {

  Bot configure(Command command);

  record Command(UserId requesterId, BotId botId, VoiceCallSettings settings) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(settings, "settings");
    }
  }
}
