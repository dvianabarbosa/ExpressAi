package com.expressai.persistence.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.owneraction.OwnerActionLogRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

/** V127 supervisor columns and the action log's actor (openspec assistant-supervisor). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({ConversationRepositoryAdapter.class, BotRepositoryAdapter.class,
    UserRepositoryAdapter.class, OwnerActionLogRepositoryAdapter.class})
class SupervisorStateIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 = Instant.parse("2026-12-08T10:00:00.123456789Z");

  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;
  @Autowired OwnerActionLogRepository actionLog;

  @Test
  void noteFlagAndReadMarkerRoundTrip() {
    Conversation conv = seed();
    conv.leaveSupervisorNote("apologise first", T0);
    conv.flag("angry", T0);
    conv.markOwnerRead(T0);
    conversations.save(conv);

    Conversation reloaded = conversations.findById(conv.id()).orElseThrow();
    assertThat(reloaded.supervisorNote()).contains("apologise first");
    assertThat(reloaded.supervisorNoteAt()).isEqualTo(conv.supervisorNoteAt());
    assertThat(reloaded.flagReason()).contains("angry");
    assertThat(reloaded.ownerReadAt()).isPresent();
  }

  @Test
  void savingAStaleAggregateKeepsANoteLeftInBetween() {
    Conversation seeded = seed();
    Conversation stale = conversations.findById(seeded.id()).orElseThrow();
    Conversation supervisor = conversations.findById(seeded.id()).orElseThrow();
    supervisor.leaveSupervisorNote("left mid-turn", T0);
    conversations.save(supervisor);

    stale.pauseBot(T0.plusSeconds(1));
    conversations.save(stale);

    assertThat(conversations.findById(seeded.id()).orElseThrow().supervisorNote())
        .contains("left mid-turn");
  }

  @Test
  void compareAndClearOnlyRemovesTheNoteThatWasRead() {
    Conversation conv = seed();
    conv.leaveSupervisorNote("read by the turn", T0);
    conversations.save(conv);
    Instant read = conversations.findById(conv.id()).orElseThrow().supervisorNoteAt().orElseThrow();
    Conversation newer = conversations.findById(conv.id()).orElseThrow();
    newer.leaveSupervisorNote("newer", T0.plusSeconds(5));
    conversations.save(newer);

    conversations.clearSupervisorNote(conv.id(), read);
    assertThat(conversations.findById(conv.id()).orElseThrow().supervisorNote()).contains("newer");

    conversations.clearSupervisorNote(conv.id(), newer.supervisorNoteAt().orElseThrow());
    assertThat(conversations.findById(conv.id()).orElseThrow().supervisorNote()).isEmpty();
  }

  @Test
  void aDashboardThreadRoundTrips() {
    BotId bot = seedBot();
    Conversation conv = Conversation.startDashboard(
        ConversationId.of("c_dash_" + System.nanoTime()), bot,
        WhatsappJid.ofDashboard(bot.value()), T0);
    conversations.save(conv);

    Conversation reloaded = conversations.findById(conv.id()).orElseThrow();
    assertThat(reloaded.channel()).isEqualTo(ConversationChannel.DASHBOARD);
    assertThat(reloaded.isOwnerAdmin()).isTrue();
  }

  @Test
  void theActionLogRoundTripsBothActors() {
    Conversation conv = seed();
    actionLog.append(new OwnerActionRecord("a_owner_" + System.nanoTime(), conv.id(),
        "send_email", "email", OwnerActionRecord.Status.EXECUTED, null, T0));
    actionLog.append(new OwnerActionRecord("a_sup_" + System.nanoTime(), conv.id(),
        "pause_conversation", "paused", OwnerActionRecord.Status.EXECUTED, null,
        T0.plusSeconds(1), OwnerActionRecord.Actor.SUPERVISOR));

    assertThat(actionLog.recentByConversation(conv.id(), 5))
        .extracting(OwnerActionRecord::actor)
        .containsExactly(OwnerActionRecord.Actor.SUPERVISOR, OwnerActionRecord.Actor.OWNER);
  }

  private Conversation seed() {
    BotId bot = seedBot();
    Conversation conv = Conversation.start(ConversationId.of("c_sup_" + System.nanoTime()), bot,
        WhatsappJid.of("34600000001@s.whatsapp.net"), T0);
    return conversations.save(conv);
  }

  private BotId seedBot() {
    UserId owner = UserId.of("u_sup_" + System.nanoTime());
    users.save(User.newSignup(owner, Email.of(owner.value() + "@example.com"), T0));
    BotId id = BotId.of("b_sup_" + System.nanoTime());
    bots.save(Bot.create(id, owner, "Luna", "personality", T0));
    return id;
  }
}
