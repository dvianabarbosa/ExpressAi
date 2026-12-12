package com.expressai.application.port.in;

import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Reads whether the bot's catalog is connected to its WhatsApp Business Account and stamps (or
 *  clears) {@code wabaConnectedAt} accordingly. Read-only against Meta: the connection itself is
 *  made by the owner in WhatsApp Manager, because Meta refuses {@code POST /{waba}/product_catalogs}
 *  for SMB-type businesses ("(#10) This operation can not be performed on SMB business type",
 *  2026-09-03). */
public interface CheckCatalogWabaConnectionUseCase {
  BotAsset check(Command command);
  record Command(UserId requestingUser, BotId botId) {
    public Command {
      Objects.requireNonNull(requestingUser, "requestingUser");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
