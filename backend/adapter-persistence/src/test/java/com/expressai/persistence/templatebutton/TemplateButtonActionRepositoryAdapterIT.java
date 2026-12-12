package com.expressai.persistence.templatebutton;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.TemplateButtonActionRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.ButtonActionType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({
    TemplateButtonActionRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class,
    TemplateButtonActionRepositoryAdapterIT.Beans.class
})
class TemplateButtonActionRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-06-04T12:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @TestConfiguration
  static class Beans {
    @Bean IdGenerator idGenerator() {
      AtomicInteger seq = new AtomicInteger();
      return () -> "tba_" + seq.incrementAndGet();
    }
    @Bean Clock clock() {
      return () -> T0;
    }
  }

  @Autowired TemplateButtonActionRepository repo;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;

  @BeforeEach
  void seed() {
    UserId ownerId = UserId.of("u_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "p", T0));
  }

  @Test
  void replaceAndFindRoundTrips() {
    repo.replaceForTemplate(botId, "promo", List.of(
        new TemplateButtonAction(botId, "promo", 0, ButtonActionType.PLEDGE, 1),
        new TemplateButtonAction(botId, "promo", 1, ButtonActionType.PLEDGE, 2),
        new TemplateButtonAction(botId, "promo", 2, ButtonActionType.ASK_QUANTITY, null)));

    List<TemplateButtonAction> loaded = repo.findByBotIdAndTemplateName(botId, "promo");
    assertThat(loaded).hasSize(3);
    assertThat(loaded.get(0).type()).isEqualTo(ButtonActionType.PLEDGE);
    assertThat(loaded.get(0).param()).isEqualTo(1);
    assertThat(loaded.get(2).type()).isEqualTo(ButtonActionType.ASK_QUANTITY);
  }

  @Test
  void replaceClearsPreviousBindings() {
    repo.replaceForTemplate(botId, "promo", List.of(
        new TemplateButtonAction(botId, "promo", 0, ButtonActionType.OPT_OUT, null),
        new TemplateButtonAction(botId, "promo", 1, ButtonActionType.PLEDGE, 2)));
    repo.replaceForTemplate(botId, "promo", List.of(
        new TemplateButtonAction(botId, "promo", 0, ButtonActionType.OPT_OUT, null)));

    assertThat(repo.findByBotIdAndTemplateName(botId, "promo")).hasSize(1);
    assertThat(repo.findByBotIdAndTemplateName(botId, "other")).isEmpty();
  }
}
