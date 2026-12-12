package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.OwnerAlertScope;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BotOwnerAlertsTest {

  private static final Instant NOW = Instant.parse("2026-09-01T10:00:00Z");

  private static Bot bot() {
    return Bot.create(BotId.of("b-1"), UserId.of("u-1"), "Ana", "personality", NOW);
  }

  @Test
  void alertsAreOnWithScopeAllByDefault() {
    Bot bot = bot();
    assertThat(bot.ownerAlertsEnabled()).isTrue();
    assertThat(bot.ownerAlertsScope()).isEqualTo(OwnerAlertScope.ALL);
  }

  @Test
  void configureOwnerAlertsStoresBothAndBumpsUpdatedAt() {
    Bot bot = bot();
    Instant later = NOW.plusSeconds(60);
    bot.configureOwnerAlerts(false, OwnerAlertScope.HANDOFF_ONLY, later);
    assertThat(bot.ownerAlertsEnabled()).isFalse();
    assertThat(bot.ownerAlertsScope()).isEqualTo(OwnerAlertScope.HANDOFF_ONLY);
    assertThat(bot.updatedAt()).isEqualTo(later);
  }

  @Test
  void configureOwnerAlertsRejectsANullScope() {
    assertThatThrownBy(() -> bot().configureOwnerAlerts(true, null, NOW))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void scopeFromStringIsLenient() {
    assertThat(OwnerAlertScope.fromString("new_only")).isEqualTo(OwnerAlertScope.NEW_ONLY);
    assertThat(OwnerAlertScope.fromString(null)).isEqualTo(OwnerAlertScope.ALL);
    assertThat(OwnerAlertScope.fromString("garbage")).isEqualTo(OwnerAlertScope.ALL);
  }
}
