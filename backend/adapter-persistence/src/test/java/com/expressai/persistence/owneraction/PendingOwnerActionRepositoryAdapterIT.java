package com.expressai.persistence.owneraction;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.PendingOwnerActionRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.PendingOwnerAction;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.conversation.ConversationRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/** TTL and replacement semantics for pending owner actions (spec 2026-08-29-owner-admin-agent
 *  §5, finding 3 of the whole-branch review): expiry lives in the derived query
 *  findByConversationIdAndExpiresAtAfter and replacement lives in jpa.save()'s merge-on-PK
 *  behavior — conversation_id is the entity's @Id. Neither had a test before this. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({
    PendingOwnerActionRepositoryAdapter.class,
    ConversationRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class,
    PendingOwnerActionRepositoryAdapterIT.Beans.class
})
class PendingOwnerActionRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-08-29T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @TestConfiguration
  static class Beans {
    @Bean Clock clock() {
      return () -> T0;
    }
  }

  @Autowired PendingOwnerActionRepository repo;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;
  @Autowired JpaPendingOwnerActionRepository jpa;

  private ConversationId conversationId;

  @BeforeEach
  void seed() {
    UserId ownerId = UserId.of("u_poa_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    BotId botId = BotId.of("b_poa_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
    conversationId = ConversationId.of("c_poa_" + System.nanoTime());
    conversations.save(Conversation.start(
        conversationId, botId, WhatsappJid.of("34600000094@s.whatsapp.net"), T0));
  }

  @Test
  void anExpiredRowIsNotReturnedByFindActiveByConversation() {
    repo.put(new PendingOwnerAction(
        conversationId, "send_email", Map.of("to", "a@b.com"), "resumen",
        T0.plusSeconds(600)));

    // "active" is decided at lookup (spec): the row still exists, but "now" has moved past
    // expires_at.
    assertThat(repo.findActiveByConversation(conversationId, T0.plusSeconds(601))).isEmpty();
    assertThat(repo.findActiveByConversation(conversationId, T0.plusSeconds(599))).isPresent();
  }

  @Test
  void puttingTwiceForTheSameConversationLeavesOneRowCarryingTheNewerArgsSummaryAndExpiry() {
    repo.put(new PendingOwnerAction(
        conversationId, "send_email", Map.of("to", "old@x.com"), "resumen viejo",
        T0.plusSeconds(600)));
    repo.put(new PendingOwnerAction(
        conversationId, "send_email", Map.of("to", "new@x.com"), "resumen nuevo",
        T0.plusSeconds(900)));

    assertThat(jpa.count()).isEqualTo(1);
    PendingOwnerAction active =
        repo.findActiveByConversation(conversationId, T0.plusSeconds(1)).orElseThrow();
    assertThat(active.args()).containsEntry("to", "new@x.com");
    assertThat(active.summary()).isEqualTo("resumen nuevo");
    assertThat(active.expiresAt()).isEqualTo(T0.plusSeconds(900));
  }

  @Test
  void deleteRemovesTheRow() {
    repo.put(new PendingOwnerAction(
        conversationId, "send_email", Map.of("to", "a@b.com"), "resumen",
        T0.plusSeconds(600)));
    assertThat(repo.findActiveByConversation(conversationId, T0.plusSeconds(1))).isPresent();

    repo.delete(conversationId);

    assertThat(repo.findActiveByConversation(conversationId, T0.plusSeconds(1))).isEmpty();
    assertThat(jpa.count()).isZero();
  }
}
