package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/**
 * Removes the CATALOG-type asset owned by a bot. CASCADEs in V10 take care of
 * {@code catalog_metadata} and any {@code catalog_items}. Replaces the legacy
 * {@code DetachBotCatalogUseCase} — under the new model catalogs are owned by bots 1:1, so
 * "detaching" is just deletion.
 */
public interface DeleteBotCatalogUseCase {

  void delete(Command command);

  record Command(UserId requestingUser, BotId botId) {

    public Command {
      Objects.requireNonNull(requestingUser, "requestingUser");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
