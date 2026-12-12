package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.ReferralId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ReferralTest {

  private static final ReferralId ID = ReferralId.of("ref_1");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final ConversationId REFERRER = ConversationId.of("c_a");
  private static final ConversationId REFEREE = ConversationId.of("c_b");
  private static final Instant NOW = Instant.parse("2026-06-06T10:00:00Z");

  @Test
  void createStartsPendingFirstOrder() {
    Referral referral = Referral.create(ID, BOT_ID, REFERRER, REFEREE, "MARTA742", NOW);

    assertThat(referral.id()).isEqualTo(ID);
    assertThat(referral.botId()).isEqualTo(BOT_ID);
    assertThat(referral.referrerConversationId()).isEqualTo(REFERRER);
    assertThat(referral.refereeConversationId()).isEqualTo(REFEREE);
    assertThat(referral.codeUsed()).isEqualTo("MARTA742");
    assertThat(referral.status()).isEqualTo(Referral.Status.PENDING_FIRST_ORDER);
    assertThat(referral.isPending()).isTrue();
    assertThat(referral.completedAt()).isEmpty();
  }

  @Test
  void createRejectsSelfReferral() {
    assertThatThrownBy(() -> Referral.create(ID, BOT_ID, REFERRER, REFERRER, "MARTA742", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("refer themselves");
  }

  @Test
  void completeFlipsStatusAndStampsCompletedAt() {
    Referral referral = Referral.create(ID, BOT_ID, REFERRER, REFEREE, "MARTA742", NOW);
    Instant later = NOW.plusSeconds(3600);

    referral.complete(later);

    assertThat(referral.status()).isEqualTo(Referral.Status.COMPLETED);
    assertThat(referral.isPending()).isFalse();
    assertThat(referral.completedAt()).contains(later);
  }

  @Test
  void completeIsIdempotent() {
    Referral referral = Referral.create(ID, BOT_ID, REFERRER, REFEREE, "MARTA742", NOW);
    Instant first = NOW.plusSeconds(3600);

    referral.complete(first);
    referral.complete(first.plusSeconds(120));

    // A retry must not move the completion timestamp.
    assertThat(referral.completedAt()).contains(first);
  }
}
