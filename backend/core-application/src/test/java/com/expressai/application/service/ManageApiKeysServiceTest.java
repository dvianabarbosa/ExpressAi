package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.ApiKeyRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.ApiKey;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.ApiKeyId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ManageApiKeysServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-18T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final UserId OWNER = UserId.of("u-1");

  @Mock private ApiKeyRepository apiKeys;
  @Mock private BotRepository bots;
  @Mock private Clock clock;

  private ManageApiKeysService service;

  @BeforeEach
  void setUp() {
    service = new ManageApiKeysService(
        apiKeys, bots, () -> "abcdef1234567890abcdef1234567890", raw -> "hash(" + raw + ")",
        () -> "key-1", clock);
  }

  private Bot integrationsBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INTEGRATIONS), NOW);
    return bot;
  }

  @Test
  void createStoresHashAndReturnsRawKeyOnce() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(integrationsBot()));
    when(clock.now()).thenReturn(NOW);

    var created = service.create(OWNER, BOT_ID, "Zapier");

    assertThat(created.rawKey()).isEqualTo("xai_abcdef1234567890abcdef1234567890");
    ApiKey key = created.key();
    assertThat(key.keyHash()).isEqualTo("hash(xai_abcdef1234567890abcdef1234567890)");
    assertThat(key.keyPrefix()).isEqualTo("xai_abcdef");
    assertThat(key.last4()).isEqualTo("7890");
    assertThat(key.name()).isEqualTo("Zapier");
    assertThat(key.isActive()).isTrue();
    verify(apiKeys).save(key);
  }

  @Test
  void revokeMarksKeyInactive() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(integrationsBot()));
    when(clock.now()).thenReturn(NOW);
    ApiKey key = ApiKey.create(
        ApiKeyId.of("key-1"), BOT_ID, "Zapier", "xai_abcdef", "7890", "h", NOW.minusSeconds(60));
    when(apiKeys.findById(ApiKeyId.of("key-1"))).thenReturn(Optional.of(key));

    service.revoke(OWNER, BOT_ID, ApiKeyId.of("key-1"));

    assertThat(key.isActive()).isFalse();
    assertThat(key.revokedAt()).contains(NOW);
    verify(apiKeys).save(key);
  }

  @Test
  void refusesBotWithoutIntegrationsCapability() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW);
    bot.setCapabilities(List.of(), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.create(OWNER, BOT_ID, "Zapier"))
        .isInstanceOf(CapabilityNotProvisionedException.class);
  }
}
