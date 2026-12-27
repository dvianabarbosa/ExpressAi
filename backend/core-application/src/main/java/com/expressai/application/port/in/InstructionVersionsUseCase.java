package com.expressai.application.port.in;

import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;

public interface InstructionVersionsUseCase {
  record History(boolean locked, List<InstructionVersion> versions) {}

  History list(UserId user, BotId bot);

  String restore(UserId user, BotId bot, String versionId);
}
