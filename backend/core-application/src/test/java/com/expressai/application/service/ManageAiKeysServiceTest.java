package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.application.port.in.ManageAiKeysUseCase.AiKeyView;
import com.expressai.application.port.out.AccountAiKeyRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.SecretCipher;
import com.expressai.application.port.out.TestAiKeyGateway.Outcome;
import com.expressai.application.spend.AiKeyRejectedException;
import com.expressai.application.spend.AiKeyTestUnavailableException;
import com.expressai.application.spend.OwnerAiKeys;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ManageAiKeysServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
  private static final UserId OWNER = UserId.of("u_1");

  /** Keyed by "user|provider". */
  private final Map<String, AccountAiKeyRepository.Key> rows = new HashMap<>();
  private final List<String> tested = new ArrayList<>();
  private Outcome outcome = Outcome.ok();
  private OwnerAiKeys ownerKeys;
  private ManageAiKeysService service;

  private final AccountAiKeyRepository repository = new AccountAiKeyRepository() {
    @Override public Optional<Key> find(String userId, AiProvider provider) {
      return Optional.ofNullable(rows.get(userId + "|" + provider));
    }
    @Override public List<KeyInfo> list(String userId) {
      return rows.values().stream().filter(k -> k.userId().equals(userId))
          .map(k -> new KeyInfo(k.provider(), k.status(), k.last4(), k.failingReason(),
              k.verifiedAt())).toList();
    }
    @Override public void save(String userId, AiProvider provider, String apiKey, Instant now) {
      rows.put(userId + "|" + provider, new Key(userId, provider, "v1:" + apiKey,
          apiKey.substring(apiKey.length() - 4), AiKeyStatus.ACTIVE, now, null, null));
    }
    @Override public boolean delete(String userId, AiProvider provider) {
      return rows.remove(userId + "|" + provider) != null;
    }
    @Override public boolean markFailing(String userId, AiProvider provider,
        AiKeyFailureReason reason, Instant now) {
      return false;
    }
    @Override public List<FailingKey> unnotifiedFailing() {
      return List.of();
    }
    @Override public boolean claimFailingNotice(String userId, AiProvider provider, Instant at) {
      return false;
    }
    @Override public Optional<String> ownerOfBot(String botId) {
      return Optional.empty();
    }
  };

  @BeforeEach
  void setUp() {
    Clock clock = () -> NOW;
    SecretCipher cipher = new SecretCipher() {
      @Override public String encrypt(String plaintext) { return "v1:" + plaintext; }
      @Override public String decrypt(String ciphertext) { return ciphertext.substring(3); }
    };
    ownerKeys = new OwnerAiKeys(repository, cipher, clock);
    service = new ManageAiKeysService(repository, (provider, key) -> {
      tested.add(provider + ":" + key);
      return outcome;
    }, ownerKeys, clock);
  }

  @Test
  void listsEveryProviderWithNoneWhereNothingIsSaved() {
    service.save(OWNER, AiProvider.OPENAI, "sk-openai-9876");

    List<AiKeyView> views = service.list(OWNER);

    assertThat(views).extracting(AiKeyView::provider)
        .containsExactly(AiProvider.ANTHROPIC, AiProvider.OPENAI, AiProvider.GEMINI);
    assertThat(views).extracting(AiKeyView::status).containsExactly("NONE", "ACTIVE", "NONE");
    assertThat(views.get(1).last4()).isEqualTo("9876");
    assertThat(views.toString()).doesNotContain("sk-openai");
  }

  @Test
  void aKeyThatPassesTheTestIsSavedAndTheCacheForgetsTheOldOne() {
    service.save(OWNER, AiProvider.ANTHROPIC, "sk-ant-old-1111");
    assertThat(ownerKeys.findForAccount("u_1", AiProvider.ANTHROPIC)).isPresent(); // cached

    AiKeyView view = service.save(OWNER, AiProvider.ANTHROPIC, "  sk-ant-new-2222 ");

    assertThat(view.status()).isEqualTo("ACTIVE");
    assertThat(view.last4()).isEqualTo("2222");
    assertThat(tested).last().isEqualTo("ANTHROPIC:sk-ant-new-2222");
    assertThat(ownerKeys.findForAccount("u_1", AiProvider.ANTHROPIC).orElseThrow().last4())
        .isEqualTo("2222");
  }

  @Test
  void aRejectedKeySavesNothingAndKeepsTheExistingOne() {
    service.save(OWNER, AiProvider.ANTHROPIC, "sk-ant-old-1111");
    outcome = Outcome.rejected(AiKeyFailureReason.INVALID_KEY);

    assertThatThrownBy(() -> service.save(OWNER, AiProvider.ANTHROPIC, "sk-ant-typo-2222"))
        .isInstanceOfSatisfying(AiKeyRejectedException.class,
            e -> assertThat(e.reason()).isEqualTo(AiKeyFailureReason.INVALID_KEY))
        .hasMessageNotContaining("typo");

    assertThat(rows.get("u_1|ANTHROPIC").last4()).isEqualTo("1111");
  }

  @Test
  void anUnreachableProviderSavesNothing() {
    outcome = Outcome.unreachable();

    assertThatThrownBy(() -> service.save(OWNER, AiProvider.GEMINI, "AIza-key-3333"))
        .isInstanceOf(AiKeyTestUnavailableException.class);

    assertThat(rows).isEmpty();
  }

  @Test
  void aBlankOrSpacedKeyIsRefusedBeforeAnyProviderCall() {
    assertThatThrownBy(() -> service.save(OWNER, AiProvider.OPENAI, "  "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.save(OWNER, AiProvider.OPENAI, "sk two words"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.save(OWNER, AiProvider.OPENAI, null))
        .isInstanceOf(IllegalArgumentException.class);

    assertThat(tested).isEmpty();
  }

  @Test
  void removingAKeyForgetsItInTheCacheToo() {
    service.save(OWNER, AiProvider.OPENAI, "sk-openai-9876");
    assertThat(ownerKeys.findForAccount("u_1", AiProvider.OPENAI)).isPresent();

    service.remove(OWNER, AiProvider.OPENAI);

    assertThat(ownerKeys.findForAccount("u_1", AiProvider.OPENAI)).isEmpty();
    assertThat(service.list(OWNER)).extracting(AiKeyView::status)
        .containsOnly("NONE");
  }
}
