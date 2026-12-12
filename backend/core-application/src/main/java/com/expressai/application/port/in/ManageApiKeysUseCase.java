package com.expressai.application.port.in;

import com.expressai.domain.entity.ApiKey;
import com.expressai.domain.id.ApiKeyId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;

/** Owner-facing management of a bot's public-API keys. The raw key is returned exactly once — on
 *  create — and only its hash is stored. */
public interface ManageApiKeysUseCase {

  List<ApiKey> list(UserId requesterId, BotId botId);

  /** @return the created key row plus the raw key (shown once). */
  Created create(UserId requesterId, BotId botId, String name);

  void revoke(UserId requesterId, BotId botId, ApiKeyId keyId);

  record Created(ApiKey key, String rawKey) {}
}
