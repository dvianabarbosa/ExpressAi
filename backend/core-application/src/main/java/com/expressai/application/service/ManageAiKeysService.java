package com.expressai.application.service;

import com.expressai.application.port.in.ManageAiKeysUseCase;
import com.expressai.application.port.out.AccountAiKeyRepository;
import com.expressai.application.port.out.AccountAiKeyRepository.KeyInfo;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.TestAiKeyGateway;
import com.expressai.application.port.out.TestAiKeyGateway.Outcome;
import com.expressai.application.spend.AiKeyRejectedException;
import com.expressai.application.spend.AiKeyTestUnavailableException;
import com.expressai.application.spend.OwnerAiKeys;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.id.UserId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public final class ManageAiKeysService implements ManageAiKeysUseCase {

  /** Longer than any real provider key; a bound on what the owner can make us send out. */
  static final int MAX_KEY_LENGTH = 512;

  private final AccountAiKeyRepository keys;
  private final TestAiKeyGateway tester;
  private final OwnerAiKeys ownerKeys;
  private final Clock clock;

  public ManageAiKeysService(AccountAiKeyRepository keys, TestAiKeyGateway tester,
      OwnerAiKeys ownerKeys, Clock clock) {
    this.keys = Objects.requireNonNull(keys, "keys");
    this.tester = Objects.requireNonNull(tester, "tester");
    this.ownerKeys = Objects.requireNonNull(ownerKeys, "ownerKeys");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public List<AiKeyView> list(UserId userId) {
    Map<AiProvider, KeyInfo> saved = keys.list(userId.value()).stream()
        .collect(Collectors.toMap(KeyInfo::provider, Function.identity()));
    return Arrays.stream(AiProvider.values()).map(p -> view(p, saved.get(p))).toList();
  }

  @Override
  public AiKeyView save(UserId userId, AiProvider provider, String apiKey) {
    String key = apiKey == null ? "" : apiKey.strip();
    if (key.isEmpty() || key.length() > MAX_KEY_LENGTH || key.chars().anyMatch(Character::isWhitespace)) {
      throw new IllegalArgumentException("the API key is not valid");
    }
    Outcome outcome = tester.test(provider, key);
    switch (outcome.status()) {
      case REJECTED -> throw new AiKeyRejectedException(provider, outcome.reason());
      case UNREACHABLE -> throw new AiKeyTestUnavailableException(provider);
      case OK -> { }
    }
    keys.save(userId.value(), provider, key, clock.now());
    ownerKeys.evict(userId.value());
    return keys.list(userId.value()).stream()
        .filter(k -> k.provider() == provider).findFirst()
        .map(k -> view(provider, k)).orElseGet(() -> view(provider, null));
  }

  @Override
  public void remove(UserId userId, AiProvider provider) {
    keys.delete(userId.value(), provider);
    ownerKeys.evict(userId.value());
  }

  private static AiKeyView view(AiProvider provider, KeyInfo info) {
    if (info == null) {
      return new AiKeyView(provider, "NONE", null, null, null);
    }
    return new AiKeyView(provider, info.status().name(), info.last4(), info.failingReason(),
        info.verifiedAt());
  }
}
