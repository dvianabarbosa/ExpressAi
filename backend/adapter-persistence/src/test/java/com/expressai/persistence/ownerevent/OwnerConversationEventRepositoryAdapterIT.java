package com.expressai.persistence.ownerevent;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.OwnerConversationEventRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerConversationEvent;
import com.expressai.domain.entity.OwnerConversationEvent.Kind;
import com.expressai.domain.entity.OwnerConversationEvent.Outcome;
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
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({
    OwnerConversationEventRepositoryAdapter.class,
    ConversationRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class
})
class OwnerConversationEventRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-09-01T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
  private static long counter = 0;

  @Autowired OwnerConversationEventRepository repo;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private record Fixture(BotId botId, ConversationId conversationId) {}

  private Fixture seed() {
    UserId ownerId = UserId.of("u_oce_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    BotId botId = BotId.of("b_oce_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
    ConversationId conversationId = ConversationId.of("c_oce_" + System.nanoTime());
    conversations.save(Conversation.start(conversationId, botId,
        WhatsappJid.of("34600" + String.format("%06d", counter++) + "@s.whatsapp.net"), T0));
    return new Fixture(botId, conversationId);
  }

  private static OwnerConversationEvent event(Fixture f, String id, Kind kind, Instant at) {
    return OwnerConversationEvent.pending(id, f.botId(), f.conversationId(), kind, "Marta",
        "A que hora abris?", 2, at.minusSeconds(86400), at);
  }

  @Test
  void pendingRowsRoundTripOldestFirstAndListTheBotOnce() {
    Fixture f = seed();
    repo.save(event(f, "e2", Kind.RETURNING, T0.plusSeconds(60)));
    repo.save(event(f, "e1", Kind.NEW_CUSTOMER, T0));

    assertThat(repo.botIdsWithPending()).contains(f.botId());
    List<OwnerConversationEvent> pending = repo.findPendingByBot(f.botId());
    assertThat(pending).extracting(OwnerConversationEvent::id).containsExactly("e1", "e2");
    OwnerConversationEvent first = pending.get(0);
    assertThat(first.contactLabel()).isEqualTo("Marta");
    assertThat(first.snippet()).isEqualTo("A que hora abris?");
    assertThat(first.orderCount()).isEqualTo(2);
    assertThat(first.previousVisitAt()).isEqualTo(T0.minusSeconds(86400));
    assertThat(first.isPending()).isTrue();
  }

  @Test
  void tryClaimWinsOnceThenLoses() {
    Fixture f = seed();
    repo.save(event(f, "e1", Kind.HANDOFF, T0));

    assertThat(repo.tryClaim("e1", T0.plusSeconds(5))).isTrue();
    assertThat(repo.tryClaim("e1", T0.plusSeconds(6))).isFalse();
    assertThat(repo.tryClaim("does-not-exist", T0)).isFalse();
    assertThat(repo.findPendingByBot(f.botId())).isEmpty();
    assertThat(repo.botIdsWithPending()).doesNotContain(f.botId());
  }

  @Test
  void setOutcomeRecordsHowAClaimedBatchEndedAndRecentIncludesClaimedRows() {
    Fixture f = seed();
    repo.save(event(f, "e1", Kind.NEW_CUSTOMER, T0));
    repo.save(event(f, "e2", Kind.RETURNING, T0.plusSeconds(30)));
    repo.tryClaim("e1", T0.plusSeconds(60));
    repo.setOutcome(List.of("e1"), Outcome.SENT);

    List<OwnerConversationEvent> recent =
        repo.findRecentByBot(f.botId(), T0.minusSeconds(1), 10);
    assertThat(recent).extracting(OwnerConversationEvent::id).containsExactly("e2", "e1");
    assertThat(recent.get(1).outcome()).isEqualTo(Outcome.SENT);
    assertThat(recent.get(1).notifiedAt()).isEqualTo(T0.plusSeconds(60));
    assertThat(recent.get(0).outcome()).isNull();
    assertThat(repo.findRecentByBot(f.botId(), T0.plusSeconds(10), 10))
        .extracting(OwnerConversationEvent::id).containsExactly("e2");
    assertThat(repo.findRecentByBot(f.botId(), T0.minusSeconds(1), 1)).hasSize(1);
  }
}
