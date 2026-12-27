package com.expressai.persistence.reminder;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OneShotReminderId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.conversation.ConversationRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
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
  OneShotReminderRepositoryAdapter.class,
  ConversationRepositoryAdapter.class,
  BotRepositoryAdapter.class,
  UserRepositoryAdapter.class
})
class OneShotReminderRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-09-05T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired OneShotReminderRepository reminders;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private ConversationId ownerThread;
  private ConversationId otherThread;

  @BeforeEach
  void seed() {
    UserId ownerId = UserId.of("u_rem_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    BotId botId = BotId.of("b_rem_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
    ownerThread = ConversationId.of("c_rem_owner_" + System.nanoTime());
    otherThread = ConversationId.of("c_rem_other_" + System.nanoTime());
    conversations.save(Conversation.start(
        ownerThread, botId, WhatsappJid.of("34670111222@s.whatsapp.net"), T0));
    conversations.save(Conversation.start(
        otherThread, botId, WhatsappJid.of("34670333444@s.whatsapp.net"), T0));
  }

  private OneShotReminder pending(String id, ConversationId thread, Instant fireAt) {
    return OneShotReminder.create(
        OneShotReminderId.of(id + "_" + System.nanoTime()), thread, fireAt, "instr " + id,
        null, T0);
  }

  @Autowired JpaOneShotReminderRepository jpa;

  /** The unlink teardown's write: one statement, only this thread, only unfired. */
  @Test
  void deletePendingByConversationRemovesOnlyThatThreadsUnfiredReminders() {
    OneShotReminder later = pending("later", ownerThread, T0.plusSeconds(7200));
    OneShotReminder sooner = pending("sooner", ownerThread, T0.plusSeconds(3600));
    OneShotReminder fired = pending("fired", ownerThread, T0.plusSeconds(60));
    fired.markFired(T0.plusSeconds(61));
    OneShotReminder elsewhere = pending("elsewhere", otherThread, T0.plusSeconds(3600));
    reminders.save(later);
    reminders.save(sooner);
    reminders.save(fired);
    reminders.save(elsewhere);

    reminders.deletePendingByConversation(ownerThread);
    reminders.deletePendingByConversation(ownerThread); // idempotent

    assertThat(jpa.findById(later.id().value())).isEmpty();
    assertThat(jpa.findById(sooner.id().value())).isEmpty();
    assertThat(jpa.findById(fired.id().value())).isPresent();
    assertThat(reminders.findDue(T0.plusSeconds(99999)))
        .extracting(r -> r.id().value())
        .containsExactly(elsewhere.id().value());
  }

  @Test void sameThreadRetainsDifferentReminderAudiences() {
    var owner = OneShotReminder.create(OneShotReminderId.of("owner"), ownerThread,
        T0, "private", null, T0, true);
    reminders.save(owner);
    reminders.save(pending("customer", ownerThread, T0));
    assertThat(reminders.findDue(T0)).filteredOn(r -> ownerThread.equals(r.conversationId()))
        .extracting(OneShotReminder::forOwner).containsExactlyInAnyOrder(true, false);
  }
}
