package com.expressai.persistence.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Broadcast;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.BroadcastRecipientId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({
    BroadcastRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class
})
class BroadcastRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-06-03T08:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired BroadcastRepository broadcasts;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;

  @BeforeEach
  void seed() {
    UserId ownerId = UserId.of("u_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Casa Ejemplo", "friendly", T0));
  }

  private Broadcast withOneRecipient(String broadcastId, String recipientId, String wamid) {
    Broadcast b = Broadcast.create(
        BroadcastId.of(broadcastId), botId, "promo", "es", List.of("H"), List.of("Ana"), T0);
    b.addRecipient(
        BroadcastRecipientId.of(recipientId), ConversationId.of("c_1"),
        WhatsappJid.of("34600000001@s.whatsapp.net"), MessageId.of("m_1"), T0);
    broadcasts.save(b);
    if (wamid != null) {
      broadcasts.attachRecipientWabaMessageId(BroadcastRecipientId.of(recipientId), wamid);
    }
    return b;
  }

  @Test
  void savesAndReloadsCampaignWithParamsAndRecipients() {
    withOneRecipient("bc_1", "r_1", "wamid_1");

    Broadcast loaded = broadcasts.findById(BroadcastId.of("bc_1")).orElseThrow();
    assertThat(loaded.templateName()).isEqualTo("promo");
    assertThat(loaded.headerParams()).containsExactly("H");
    assertThat(loaded.bodyParams()).containsExactly("Ana");
    assertThat(loaded.recipients()).hasSize(1);
    assertThat(loaded.recipients().get(0).wabaMessageId()).contains("wamid_1");
    assertThat(loaded.recipients().get(0).status()).isEqualTo(MessageDeliveryStatus.SENT);
  }

  @Test
  void findByBotIdReturnsCampaigns() {
    withOneRecipient("bc_1", "r_1", "wamid_1");
    assertThat(broadcasts.findByBotId(botId)).hasSize(1);
  }

  @Test
  void webhookStatusUpgradesButNeverRegresses() {
    withOneRecipient("bc_1", "r_1", "wamid_1");

    broadcasts.updateRecipientStatusByWabaMessageId("wamid_1", MessageDeliveryStatus.READ, null);
    assertThat(status("bc_1")).isEqualTo(MessageDeliveryStatus.READ);

    // A late DELIVERED event must not regress READ.
    broadcasts.updateRecipientStatusByWabaMessageId("wamid_1", MessageDeliveryStatus.DELIVERED, null);
    assertThat(status("bc_1")).isEqualTo(MessageDeliveryStatus.READ);
  }

  @Test
  void unknownWamidIsIgnored() {
    withOneRecipient("bc_1", "r_1", "wamid_1");
    broadcasts.updateRecipientStatusByWabaMessageId("wamid_other", MessageDeliveryStatus.READ, null);
    assertThat(status("bc_1")).isEqualTo(MessageDeliveryStatus.SENT);
  }

  private MessageDeliveryStatus status(String broadcastId) {
    return broadcasts.findById(BroadcastId.of(broadcastId)).orElseThrow()
        .recipients().get(0).status();
  }
}
