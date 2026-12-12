package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BotPhoneContactsSyncTest {

  private static final Instant NOW = Instant.parse("2026-09-09T10:00:00Z");

  private static Bot bot() {
    return Bot.create(BotId.of("b-1"), UserId.of("u-1"), "Bot", "p", NOW.minusSeconds(86400));
  }

  @Test
  void offByDefault() {
    Bot b = bot();
    assertThat(b.phoneContactsSync()).isFalse();
    assertThat(b.phoneContactsSyncedAt()).isEmpty();
  }

  @Test
  void enableAndMarkSynced() {
    Bot b = bot();
    b.setPhoneContactsSync(true, NOW);
    b.markPhoneContactsSynced(NOW.plusSeconds(5));

    assertThat(b.phoneContactsSync()).isTrue();
    assertThat(b.phoneContactsSyncedAt()).contains(NOW.plusSeconds(5));
    assertThat(b.updatedAt()).isEqualTo(NOW.plusSeconds(5));
  }

  /** The switch depends on coexistence; disconnecting the number clears both. The last sync
   *  stamp is kept as history. */
  @Test
  void disconnectClearsTheSwitch() {
    Bot b = bot();
    b.attachWhatsappPhoneNumber("PNID_1", "+34600111222", NOW);
    b.setCoexistence(true, NOW);
    b.setPhoneContactsSync(true, NOW);
    b.markPhoneContactsSynced(NOW);

    b.disconnectWhatsapp(NOW.plusSeconds(1));

    assertThat(b.isCoexistence()).isFalse();
    assertThat(b.phoneContactsSync()).isFalse();
    assertThat(b.phoneContactsSyncedAt()).contains(NOW);
  }

  @Test
  void rehydrateSetterDoesNotBumpUpdatedAt() {
    Bot b = bot();
    Instant before = b.updatedAt();
    b.setPhoneContactsSyncState(true, NOW);
    assertThat(b.phoneContactsSync()).isTrue();
    assertThat(b.phoneContactsSyncedAt()).contains(NOW);
    assertThat(b.updatedAt()).isEqualTo(before);
  }
}
