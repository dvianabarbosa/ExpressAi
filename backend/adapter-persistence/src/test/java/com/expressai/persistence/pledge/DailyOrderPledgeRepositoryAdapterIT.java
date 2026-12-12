package com.expressai.persistence.pledge;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.conversation.ConversationRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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
    DailyOrderPledgeRepositoryAdapter.class,
    ConversationRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class
})
class DailyOrderPledgeRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-06-02T08:31:00Z").truncatedTo(ChronoUnit.MICROS);
  private static final LocalDate SERVICE_DATE = LocalDate.parse("2026-06-03");

  @Autowired DailyOrderPledgeRepository pledges;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;
  private ConversationId convoA;
  private ConversationId convoB;

  @BeforeEach
  void seed() {
    UserId ownerId = UserId.of("u_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Casa Ejemplo", "friendly", T0));
    convoA = ConversationId.of("ca_" + System.nanoTime());
    convoB = ConversationId.of("cb_" + System.nanoTime());
    conversations.save(
        Conversation.start(convoA, botId, WhatsappJid.of("34999000001@s.whatsapp.net"), T0));
    conversations.save(
        Conversation.start(convoB, botId, WhatsappJid.of("34999000002@s.whatsapp.net"), T0));
  }

  @Test
  void sumsRationsAcrossPledgesForTheDay() {
    pledges.save(DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_a"), botId, convoA, SERVICE_DATE, 2, T0));
    pledges.save(DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_b"), botId, convoB, SERVICE_DATE, 3, T0));

    assertThat(pledges.sumRationsByBotIdAndServiceDate(botId, SERVICE_DATE)).isEqualTo(5);
  }

  @Test
  void sumIsZeroWhenNoPledges() {
    assertThat(pledges.sumRationsByBotIdAndServiceDate(botId, SERVICE_DATE)).isZero();
  }

  @Test
  void reTapUpdatesQuantityInPlaceWithoutDoubleCounting() {
    pledges.save(DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_a"), botId, convoA, SERVICE_DATE, 1, T0));
    pledges.save(DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_b"), botId, convoB, SERVICE_DATE, 3, T0));

    // Customer A re-taps "2 raciones": load their existing pledge, change quantity, save.
    DailyOrderPledge existing = pledges
        .findByBotIdAndConversationIdAndServiceDate(botId, convoA, SERVICE_DATE)
        .orElseThrow();
    existing.changeQuantity(2, T0.plusSeconds(120));
    pledges.save(existing);

    // A counts as 2 (not 1+2=3): the row was updated, not duplicated. Total = 2 + 3 = 5.
    assertThat(pledges.sumRationsByBotIdAndServiceDate(botId, SERVICE_DATE)).isEqualTo(5);
    assertThat(pledges
        .findByBotIdAndConversationIdAndServiceDate(botId, convoA, SERVICE_DATE)
        .orElseThrow()
        .quantity()).isEqualTo(2);
  }

  @Test
  void paidRationsRoundTripAndSumSeparatelyFromPledgedOnes() {
    // A pledges 3 and pays 2 of them; B pledges 4, none paid. Paid sum must count A's 2 only.
    DailyOrderPledge a = DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_a"), botId, convoA, SERVICE_DATE, 3, T0);
    a.recordPayment(2, T0.plusSeconds(60).truncatedTo(ChronoUnit.MICROS));
    pledges.save(a);
    pledges.save(DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_b"), botId, convoB, SERVICE_DATE, 4, T0));

    assertThat(pledges.sumRationsByBotIdAndServiceDate(botId, SERVICE_DATE)).isEqualTo(7);
    assertThat(pledges.sumPaidRationsByBotIdAndServiceDate(botId, SERVICE_DATE)).isEqualTo(2);

    DailyOrderPledge reloaded = pledges.findById(DailyOrderPledgeId.of("pl_a")).orElseThrow();
    assertThat(reloaded.paidQuantity()).isEqualTo(2);
    assertThat(reloaded.paidAt()).contains(T0.plusSeconds(60).truncatedTo(ChronoUnit.MICROS));
  }

  @Test
  void pledgesAreScopedByServiceDate() {
    pledges.save(DailyOrderPledge.create(
        DailyOrderPledgeId.of("pl_a"), botId, convoA, SERVICE_DATE, 4, T0));

    assertThat(pledges.sumRationsByBotIdAndServiceDate(botId, SERVICE_DATE.plusDays(1))).isZero();
    assertThat(pledges
        .findByBotIdAndConversationIdAndServiceDate(botId, convoA, SERVICE_DATE.plusDays(1)))
        .isEmpty();
  }
}
