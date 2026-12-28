package com.expressai.persistence.contact;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.BotContact.Source;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.Email;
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

/** The contact directory's upsert-on-(bot, phone), the muted lookup the ingest guard runs, and
 *  the Settings-card ordering (spec 2026-09-09-muted-contacts). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({BotContactRepositoryAdapter.class, BotRepositoryAdapter.class, UserRepositoryAdapter.class})
class BotContactRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-09-09T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired BotContactRepository repo;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;

  @BeforeEach
  void seedBot() {
    UserId ownerId = UserId.of("u_bc_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_bc_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
  }

  @Test
  void saveIsAnUpsertOnBotAndPhone() {
    E164Phone phone = E164Phone.of("+34600111222");
    repo.save(BotContact.create(botId, phone, "Marta", Source.PHONE, true, T0));
    repo.save(repo.find(botId, phone).orElseThrow().withMuted(false, T0.plusSeconds(5)));

    BotContact reloaded = repo.find(botId, phone).orElseThrow();
    assertThat(repo.findForUpdate(botId, phone)).contains(reloaded);
    assertThat(repo.findForUpdate(BotId.of("other"), phone)).isEmpty();
    assertThat(reloaded.name()).isEqualTo("Marta");
    assertThat(reloaded.muted()).isFalse();
    assertThat(reloaded.createdAt()).isEqualTo(T0);
    assertThat(reloaded.updatedAt()).isEqualTo(T0.plusSeconds(5));
    assertThat(repo.countByBotId(botId)).isEqualTo(1);
  }

  @Test
  void isMutedIsTrueOnlyForMutedRows() {
    E164Phone muted = E164Phone.of("+34600000001");
    E164Phone unmuted = E164Phone.of("+34600000002");
    repo.save(BotContact.create(botId, muted, null, Source.MANUAL, true, T0));
    repo.save(BotContact.create(botId, unmuted, null, Source.MANUAL, false, T0));

    assertThat(repo.isMuted(botId, muted)).isTrue();
    assertThat(repo.isMuted(botId, unmuted)).isFalse();
    assertThat(repo.isMuted(botId, E164Phone.of("+34600000003"))).isFalse();
  }

  @Test
  void listIsMutedFirstThenNameThenPhoneWithNamelessLast() {
    repo.save(BotContact.create(botId, E164Phone.of("+34600000004"), "Zoe", Source.PHONE, false, T0));
    repo.save(BotContact.create(botId, E164Phone.of("+34600000003"), null, Source.MANUAL, true, T0));
    repo.save(BotContact.create(botId, E164Phone.of("+34600000002"), "Ana", Source.PHONE, true, T0));
    repo.save(BotContact.create(botId, E164Phone.of("+34600000001"), "Ben", Source.PHONE, true, T0));

    List<String> order = repo.findByBotId(botId).stream().map(c -> c.phone().value()).toList();

    assertThat(order).containsExactly(
        "+34600000002", "+34600000001", "+34600000003", "+34600000004");
  }

  @Test
  void deleteIsIdempotent() {
    E164Phone phone = E164Phone.of("+34600111222");
    repo.save(BotContact.create(botId, phone, null, Source.MANUAL, true, T0));

    repo.delete(botId, phone);
    repo.delete(botId, phone);

    assertThat(repo.find(botId, phone)).isEmpty();
  }
}
