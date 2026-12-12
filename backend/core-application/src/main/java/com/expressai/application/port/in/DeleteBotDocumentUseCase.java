package com.expressai.application.port.in;

import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

public interface DeleteBotDocumentUseCase {

  void delete(Command command);

  /** {@code documentId} is the {@link BotAssetId} of the DOCUMENT-type asset. */
  record Command(UserId requestingUser, BotId botId, BotAssetId documentId) {

    public Command {
      Objects.requireNonNull(requestingUser, "requestingUser");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(documentId, "documentId");
    }
  }
}
