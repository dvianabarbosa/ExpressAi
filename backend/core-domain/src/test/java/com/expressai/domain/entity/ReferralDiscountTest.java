package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.ReferralDiscountId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ReferralDiscountTest {

  private static final ReferralDiscountId ID = ReferralDiscountId.of("rd_1");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final ConversationId CONVO = ConversationId.of("c_b");
  private static final Instant NOW = Instant.parse("2026-06-06T10:00:00Z");

  private static ReferralDiscount tenPercent() {
    return ReferralDiscount.pending(
        ID, BOT_ID, CONVO, 10, ReferralDiscount.Reason.REFERRED_SIGNUP, "MARTA742", NOW);
  }

  @Test
  void pendingExposesAllFields() {
    ReferralDiscount d = tenPercent();

    assertThat(d.id()).isEqualTo(ID);
    assertThat(d.conversationId()).isEqualTo(CONVO);
    assertThat(d.percentOff()).isEqualTo(10);
    assertThat(d.reason()).isEqualTo(ReferralDiscount.Reason.REFERRED_SIGNUP);
    assertThat(d.code()).isEqualTo("MARTA742");
    assertThat(d.status()).isEqualTo(ReferralDiscount.Status.PENDING);
    assertThat(d.isPending()).isTrue();
    assertThat(d.appliedAt()).isEmpty();
  }

  @Test
  void rejectsPercentOutOfRange() {
    assertThatThrownBy(() -> ReferralDiscount.pending(
            ID, BOT_ID, CONVO, 0, ReferralDiscount.Reason.REFERRED_SIGNUP, "X", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("percentOff");
    assertThatThrownBy(() -> ReferralDiscount.pending(
            ID, BOT_ID, CONVO, 101, ReferralDiscount.Reason.REFERRED_SIGNUP, "X", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("percentOff");
  }

  @Test
  void computesDiscountAndTotalRoundingHalfUp() {
    ReferralDiscount d = tenPercent();

    // 10% of 2999 céntimos = 299.9 → 300 (HALF_UP); total = 2699.
    assertThat(d.discountMinor(2999)).isEqualTo(300);
    assertThat(d.totalAfterDiscountMinor(2999)).isEqualTo(2699);
    // Exact case.
    assertThat(d.discountMinor(3000)).isEqualTo(300);
    assertThat(d.totalAfterDiscountMinor(3000)).isEqualTo(2700);
  }

  @Test
  void discountRejectsNegativeSubtotal() {
    assertThatThrownBy(() -> tenPercent().discountMinor(-1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void markAppliedIsIdempotent() {
    ReferralDiscount d = tenPercent();
    Instant first = NOW.plusSeconds(60);

    d.markApplied(first);
    d.markApplied(first.plusSeconds(60));

    assertThat(d.status()).isEqualTo(ReferralDiscount.Status.APPLIED);
    assertThat(d.isPending()).isFalse();
    assertThat(d.appliedAt()).contains(first);
  }
}
