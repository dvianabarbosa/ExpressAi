package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class DailyOrderPledgeTest {

  private static final DailyOrderPledgeId ID = DailyOrderPledgeId.of("pl_1");
  private static final com.expressai.domain.id.BotId BOT_ID =
      com.expressai.domain.id.BotId.of("b_1");
  private static final ConversationId CONVO_ID = ConversationId.of("c_1");
  private static final LocalDate SERVICE_DATE = LocalDate.parse("2026-06-03");
  private static final Instant NOW = Instant.parse("2026-06-02T08:31:00Z");

  @Test
  void createExposesAllFields() {
    DailyOrderPledge pledge =
        DailyOrderPledge.create(ID, BOT_ID, CONVO_ID, SERVICE_DATE, 2, NOW);

    assertThat(pledge.id()).isEqualTo(ID);
    assertThat(pledge.botId()).isEqualTo(BOT_ID);
    assertThat(pledge.conversationId()).isEqualTo(CONVO_ID);
    assertThat(pledge.serviceDate()).isEqualTo(SERVICE_DATE);
    assertThat(pledge.quantity()).isEqualTo(2);
    assertThat(pledge.createdAt()).isEqualTo(NOW);
    assertThat(pledge.updatedAt()).isEqualTo(NOW);
  }

  @Test
  void createRejectsNonPositiveQuantity() {
    assertThatThrownBy(() -> DailyOrderPledge.create(ID, BOT_ID, CONVO_ID, SERVICE_DATE, 0, NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("quantity");
  }

  @Test
  void changeQuantityReplacesValueAndStampsUpdatedAt() {
    DailyOrderPledge pledge =
        DailyOrderPledge.create(ID, BOT_ID, CONVO_ID, SERVICE_DATE, 1, NOW);
    Instant later = NOW.plusSeconds(120);

    pledge.changeQuantity(2, later);

    // Re-tapping replaces rather than adds — idempotent per (bot, conversation, service date).
    assertThat(pledge.quantity()).isEqualTo(2);
    assertThat(pledge.updatedAt()).isEqualTo(later);
    assertThat(pledge.createdAt()).isEqualTo(NOW);
  }

  @Test
  void changeQuantityRejectsNonPositive() {
    DailyOrderPledge pledge =
        DailyOrderPledge.create(ID, BOT_ID, CONVO_ID, SERVICE_DATE, 1, NOW);

    assertThatThrownBy(() -> pledge.changeQuantity(0, NOW.plusSeconds(1)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("quantity");
  }
}
