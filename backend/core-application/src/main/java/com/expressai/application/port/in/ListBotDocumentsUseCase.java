package com.expressai.application.port.in;

import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

public interface ListBotDocumentsUseCase {

  /** Returns DOCUMENT-type bot assets for {@code botId}, oldest first. */
  List<BotAsset> list(Query query);

  record Query(UserId requestingUser, BotId botId) {

    public Query {
      Objects.requireNonNull(requestingUser, "requestingUser");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
