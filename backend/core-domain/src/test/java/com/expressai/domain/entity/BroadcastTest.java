package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.BroadcastRecipientId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class BroadcastTest {

  private static final Instant NOW = Instant.parse("2026-06-03T08:00:00Z");
  private static final BotId BOT = BotId.of("b_1");

  private static WhatsappJid jid(String num) {
    return WhatsappJid.of(num + "@s.whatsapp.net");
  }

  @Test
  void addRecipientAppendsInSentState() {
    Broadcast b = Broadcast.create(
        BroadcastId.of("bc_1"), BOT, "promo", "es", List.of(), List.of("Ana"), NOW);

    BroadcastRecipient r = b.addRecipient(
        BroadcastRecipientId.of("r_1"), ConversationId.of("c_1"), jid("34600000001"),
        MessageId.of("m_1"), NOW);

    assertThat(b.recipients()).hasSize(1);
    assertThat(r.status()).isEqualTo(MessageDeliveryStatus.SENT);
    assertThat(b.bodyParams()).containsExactly("Ana");
  }

  @Test
  void totalsCountEachStatus() {
    Broadcast b = Broadcast.create(
        BroadcastId.of("bc_1"), BOT, "promo", "es", List.of(), List.of(), NOW);
    BroadcastRecipient sent = b.addRecipient(
        BroadcastRecipientId.of("r_1"), ConversationId.of("c_1"), jid("1"), MessageId.of("m_1"), NOW);
    BroadcastRecipient read = b.addRecipient(
        BroadcastRecipientId.of("r_2"), ConversationId.of("c_2"), jid("2"), MessageId.of("m_2"), NOW);
    BroadcastRecipient failed = b.addRecipient(
        BroadcastRecipientId.of("r_3"), ConversationId.of("c_3"), jid("3"), MessageId.of("m_3"), NOW);
    read.attachWabaMessageId("wamid_2");
    failed.markFailed("recipient unreachable");
    // simulate a delivered status arriving via rehydrate path isn't needed; assert what we have
    assertThat(sent.status()).isEqualTo(MessageDeliveryStatus.SENT);

    Broadcast.Totals t = b.totals();
    assertThat(t.total()).isEqualTo(3);
    assertThat(t.sent()).isEqualTo(2); // sent + read(still SENT until status update)
    assertThat(t.failed()).isEqualTo(1);
  }

  @Test
  void rehydrateRoundTrips() {
    BroadcastRecipient r = BroadcastRecipient.rehydrate(
        BroadcastRecipientId.of("r_1"), BroadcastId.of("bc_1"), ConversationId.of("c_1"),
        jid("34600000001"), MessageId.of("m_1"), NOW, "wamid_1", MessageDeliveryStatus.READ, null);

    Broadcast b = Broadcast.rehydrate(
        BroadcastId.of("bc_1"), BOT, "promo", "es", List.of("H"), List.of("B1", "B2"), NOW,
        List.of(r));

    assertThat(b.templateName()).isEqualTo("promo");
    assertThat(b.headerParams()).containsExactly("H");
    assertThat(b.bodyParams()).containsExactly("B1", "B2");
    assertThat(b.recipients()).hasSize(1);
    assertThat(b.totals().read()).isEqualTo(1);
  }

  @Test
  void rejectsBlankTemplate() {
    assertThatThrownBy(() -> Broadcast.create(
        BroadcastId.of("bc_1"), BOT, "  ", "es", List.of(), List.of(), NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("templateName");
  }
}
