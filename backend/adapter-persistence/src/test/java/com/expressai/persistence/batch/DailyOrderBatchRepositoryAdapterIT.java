package com.expressai.persistence.batch;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.DailyOrderBatchRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.DailyOrderBatch;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.DailyOrderBatchId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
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
    DailyOrderBatchRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class
})
class DailyOrderBatchRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-06-02T08:01:00Z").truncatedTo(ChronoUnit.MICROS);
  private static final LocalDate SERVICE_DATE = LocalDate.parse("2026-06-02");

  @Autowired DailyOrderBatchRepository batches;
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

  @Test
  void savesAndReloadsSettledBatch() {
    batches.save(DailyOrderBatch.settle(
        DailyOrderBatchId.of("ba_1"), botId, SERVICE_DATE, 11, 10, true, T0));

    DailyOrderBatch reloaded =
        batches.findByBotIdAndServiceDate(botId, SERVICE_DATE).orElseThrow();
    assertThat(reloaded.totalRations()).isEqualTo(11);
    assertThat(reloaded.minRations()).isEqualTo(10);
    assertThat(reloaded.opened()).isTrue();
    assertThat(reloaded.settledAt()).isEqualTo(T0);
  }

  @Test
  void absentWhenDayNotSettled() {
    assertThat(batches.findByBotIdAndServiceDate(botId, SERVICE_DATE)).isEmpty();
    assertThat(batches.findByBotIdAndServiceDate(botId, SERVICE_DATE.plusDays(1))).isEmpty();
  }
}
