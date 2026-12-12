package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.BotContact.Source;
import com.expressai.domain.id.BotId;
import com.expressai.domain.valuetype.E164Phone;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BotContactTest {

  private static final Instant NOW = Instant.parse("2026-09-09T10:00:00Z");
  private static final BotId BOT = BotId.of("b-1");
  private static final E164Phone PHONE = E164Phone.of("+34600111222");

  @Test
  void createNormalisesTheName() {
    BotContact c = BotContact.create(BOT, PHONE, "  Marta \n García ", Source.MANUAL, true, NOW);
    assertThat(c.name()).isEqualTo("Marta García");
    assertThat(c.muted()).isTrue();
    assertThat(c.createdAt()).isEqualTo(NOW);
    assertThat(c.updatedAt()).isEqualTo(NOW);
  }

  @Test
  void blankNameBecomesNull() {
    assertThat(BotContact.normalizeName("   ")).isNull();
    assertThat(BotContact.normalizeName(null)).isNull();
    assertThat(BotContact.create(BOT, PHONE, "", Source.PHONE, true, NOW).nameOptional()).isEmpty();
  }

  @Test
  void controlCharactersAreDroppedAndTheCapCountsCodePoints() {
    String emoji = "😀".repeat(200);
    String normalized = BotContact.normalizeName("Eve" + emoji);
    assertThat(normalized).startsWith("Eve😀");
    assertThat(normalized.codePointCount(0, normalized.length())).isEqualTo(BotContact.NAME_MAX_LENGTH);
  }

  @Test
  void withMutedAndWithNameBumpUpdatedAtOnly() {
    BotContact c = BotContact.create(BOT, PHONE, "Marta", Source.PHONE, true, NOW);
    BotContact unmuted = c.withMuted(false, NOW.plusSeconds(5));
    assertThat(unmuted.muted()).isFalse();
    assertThat(unmuted.createdAt()).isEqualTo(NOW);
    assertThat(unmuted.updatedAt()).isEqualTo(NOW.plusSeconds(5));
    assertThat(unmuted.source()).isEqualTo(Source.PHONE);

    BotContact renamed = unmuted.withName("Marta G.", NOW.plusSeconds(9));
    assertThat(renamed.name()).isEqualTo("Marta G.");
    assertThat(renamed.muted()).isFalse();
  }
}
