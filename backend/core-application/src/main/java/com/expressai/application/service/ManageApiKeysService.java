package com.expressai.application.service;

import com.expressai.application.port.in.ManageApiKeysUseCase;
import com.expressai.application.port.out.ApiKeyRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.KeyHasher;
import com.expressai.application.port.out.TokenGenerator;
import com.expressai.domain.entity.ApiKey;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.ApiKeyId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ManageApiKeysService implements ManageApiKeysUseCase {

  /** Raw keys look like {@code xai_<token>}; the prefix column keeps enough to recognize one. */
  private static final String KEY_PREFIX = "xai_";
  private static final int STORED_PREFIX_CHARS = 10;

  private final ApiKeyRepository apiKeys;
  private final BotRepository bots;
  private final TokenGenerator tokens;
  private final KeyHasher hasher;
  private final IdGenerator ids;
  private final Clock clock;

  public ManageApiKeysService(
      ApiKeyRepository apiKeys,
      BotRepository bots,
      TokenGenerator tokens,
      KeyHasher hasher,
      IdGenerator ids,
      Clock clock) {
    this.apiKeys = Objects.requireNonNull(apiKeys, "apiKeys");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.tokens = Objects.requireNonNull(tokens, "tokens");
    this.hasher = Objects.requireNonNull(hasher, "hasher");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public List<ApiKey> list(UserId requesterId, BotId botId) {
    authorize(requesterId, botId);
    return apiKeys.findByBotId(botId);
  }

  @Override
  public Created create(UserId requesterId, BotId botId, String name) {
    authorize(requesterId, botId);
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("name must not be blank");
    }
    String rawKey = KEY_PREFIX + tokens.generate();
    ApiKey key = ApiKey.create(
        ApiKeyId.of(ids.newId()),
        botId,
        name.trim(),
        rawKey.substring(0, Math.min(STORED_PREFIX_CHARS, rawKey.length())),
        rawKey.substring(rawKey.length() - 4),
        hasher.sha256Hex(rawKey),
        clock.now());
    apiKeys.save(key);
    return new Created(key, rawKey);
  }

  @Override
  public void revoke(UserId requesterId, BotId botId, ApiKeyId keyId) {
    authorize(requesterId, botId);
    ApiKey key = apiKeys.findById(keyId)
        .filter(k -> k.botId().equals(botId))
        .orElseThrow(() -> new IllegalArgumentException("api key not found: " + keyId));
    key.revoke(clock.now());
    apiKeys.save(key);
  }

  private void authorize(UserId requesterId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    if (!bot.hasCapability(Bot.CAPABILITY_INTEGRATIONS)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INTEGRATIONS);
    }
  }
}
