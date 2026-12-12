package com.expressai.application.port.in;

import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Gives a bot its one Meta catalog: CREATE a new empty one under the owner's Meta business, or
 *  ATTACH an existing Commerce Manager catalog by id. Either way the catalog is then connected to
 *  the bot's WhatsApp Business Account when the bot has one; a connect failure does not fail the
 *  attachment and is reported in {@link Result#connectError}. Meta first, DB second. */
public interface AttachCatalogUseCase {

  Result attach(Command command);

  enum Mode { CREATE, ATTACH }

  record Command(UserId requestingUser, BotId botId, Mode mode, String businessId, String name, String catalogId) {
    public Command {
      Objects.requireNonNull(requestingUser, "requestingUser");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(mode, "mode");
      if (mode == Mode.CREATE && (isBlank(businessId) || isBlank(name))) {
        throw new IllegalArgumentException("businessId and name are required to create a catalog");
      }
      if (mode == Mode.ATTACH && isBlank(catalogId)) {
        throw new IllegalArgumentException("catalogId is required to attach a catalog");
      }
    }
    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
  }

  record Result(BotAsset asset, String connectError) {}
}
