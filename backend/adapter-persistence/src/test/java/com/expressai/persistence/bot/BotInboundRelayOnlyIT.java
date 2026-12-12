package com.expressai.persistence.bot;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({BotRepositoryAdapter.class, UserRepositoryAdapter.class})
class BotInboundRelayOnlyIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 = Instant.parse("2026-10-20T08:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  @Test
  void aNewBotAnswersNormally() {
    BotId id = seed();
    assertThat(bots.findById(id).orElseThrow().inboundRelayOnly()).isFalse();
  }

  @Test
  void theRelayOnlyFlagRoundTrips() {
    BotId id = seed();
    Bot bot = bots.findById(id).orElseThrow();
    bot.setInboundRelayOnly(true, T0.plusSeconds(1));
    bots.save(bot);
    assertThat(bots.findById(id).orElseThrow().inboundRelayOnly()).isTrue();

    Bot again = bots.findById(id).orElseThrow();
    again.setInboundRelayOnly(false, T0.plusSeconds(2));
    bots.save(again);
    assertThat(bots.findById(id).orElseThrow().inboundRelayOnly()).isFalse();
  }

  @Test
  void savingAnUnrelatedChangeKeepsTheFlag() {
    BotId id = seed();
    Bot bot = bots.findById(id).orElseThrow();
    bot.setInboundRelayOnly(true, T0.plusSeconds(1));
    bots.save(bot);
    Bot reloaded = bots.findById(id).orElseThrow();
    bots.save(reloaded);
    assertThat(bots.findById(id).orElseThrow().inboundRelayOnly()).isTrue();
  }

  private BotId seed() {
    UserId owner = UserId.of("u_rel_" + System.nanoTime());
    users.save(User.newSignup(owner, Email.of(owner.value() + "@example.com"), T0));
    BotId id = BotId.of("b_rel_" + System.nanoTime());
    bots.save(Bot.create(id, owner, "Bot", "personality", T0));
    return id;
  }
}
