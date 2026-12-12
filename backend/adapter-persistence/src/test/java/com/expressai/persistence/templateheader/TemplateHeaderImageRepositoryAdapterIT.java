package com.expressai.persistence.templateheader;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.TemplateHeaderImageRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.TemplateHeaderImage;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
    TemplateHeaderImageRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class,
    TemplateHeaderImageRepositoryAdapterIT.Beans.class
})
class TemplateHeaderImageRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-07-08T12:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @TestConfiguration
  static class Beans {
    @Bean IdGenerator idGenerator() {
      AtomicInteger seq = new AtomicInteger();
      return () -> "thi_" + seq.incrementAndGet();
    }
    @Bean Clock clock() {
      return () -> T0;
    }
  }

  @Autowired TemplateHeaderImageRepository repo;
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
  void putAndFindRoundTrips() {
    repo.put(new TemplateHeaderImage(botId, "promo", "k/template-headers/a.jpg", "image/jpeg"));

    TemplateHeaderImage loaded = repo.findByBotIdAndTemplateName(botId, "promo").orElseThrow();
    assertThat(loaded.storageKey()).isEqualTo("k/template-headers/a.jpg");
    assertThat(loaded.mimeType()).isEqualTo("image/jpeg");
    assertThat(repo.findByBotIdAndTemplateName(botId, "other")).isEmpty();
  }

  @Test
  void putReplacesExistingBindingForSameTemplate() {
    repo.put(new TemplateHeaderImage(botId, "promo", "k/a.jpg", "image/jpeg"));
    repo.put(new TemplateHeaderImage(botId, "promo", "k/b.png", "image/png"));

    TemplateHeaderImage loaded = repo.findByBotIdAndTemplateName(botId, "promo").orElseThrow();
    assertThat(loaded.storageKey()).isEqualTo("k/b.png");
    assertThat(loaded.mimeType()).isEqualTo("image/png");
  }

  @Test
  void deleteRemovesBinding() {
    repo.put(new TemplateHeaderImage(botId, "promo", "k/a.jpg", "image/jpeg"));

    repo.deleteByBotIdAndTemplateName(botId, "promo");

    assertThat(repo.findByBotIdAndTemplateName(botId, "promo")).isEmpty();
  }
}
