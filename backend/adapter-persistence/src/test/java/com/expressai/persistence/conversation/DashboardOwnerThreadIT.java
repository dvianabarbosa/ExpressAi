package com.expressai.persistence.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotMetricsRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The dashboard owner thread is never a customer conversation. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({ConversationRepositoryAdapter.class, BotMetricsRepositoryAdapter.class,
    BotRepositoryAdapter.class, UserRepositoryAdapter.class})
class DashboardOwnerThreadIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 = Instant.parse("2026-12-08T10:00:00Z");

  @Autowired ConversationRepository conversations;
  @Autowired BotMetricsRepository metrics;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  @Test
  void thirtyOwnerMessagesChangeNothingCustomersCount() {
    BotId bot = seedBot();
    Conversation thread = Conversation.startDashboard(
        ConversationId.of("c_dash_" + System.nanoTime()), bot,
        WhatsappJid.ofDashboard(bot.value()), T0);
    for (int i = 0; i < 30; i++) {
      thread.appendUserMessage(
          MessageId.of("m_" + System.nanoTime() + "_" + i), "q" + i, T0.plusSeconds(i));
    }
    thread.pauseBot(T0.plusSeconds(60));
    conversations.save(thread);

    assertThat(conversations.findVisibleByBotId(bot)).isEmpty();
    assertThat(conversations.findPausedByBotId(bot)).isEmpty();
    assertThat(conversations.findByBotId(bot)).isEmpty();
    assertThat(conversations.findByBotIdAndKind(bot, ConversationKind.OWNER_ADMIN)).isEmpty();
    assertThat(conversations.findRecentActivity(bot, T0.minusSeconds(60), 10)).isEmpty();
    assertThat(metrics.pausedConversations(List.of(bot))).isEmpty();
    assertThat(metrics.windowStats(List.of(bot), T0.minusSeconds(60), T0.plusSeconds(600)))
        .isEmpty();
  }

  @Test
  void unreadCountsAssistantPostsAfterTheReadMarker() {
    BotId bot = seedBot();
    Conversation thread = Conversation.startDashboard(
        ConversationId.of("c_dash_" + System.nanoTime()), bot,
        WhatsappJid.ofDashboard(bot.value()), T0);
    thread.appendUserMessage(MessageId.of("u_" + System.nanoTime()), "hi", T0);
    thread.appendAssistantMessage(MessageId.of("a_" + System.nanoTime()), "one", T0.plusSeconds(1));
    thread.appendAssistantMessage(MessageId.of("b_" + System.nanoTime()), "two", T0.plusSeconds(2));
    conversations.save(thread);

    assertThat(conversations.countOwnerUnread(List.of(bot))).containsEntry(bot, 2);

    conversations.markDashboardRead(thread.id(), T0.plusSeconds(3));
    assertThat(conversations.countOwnerUnread(List.of(bot))).isEmpty();
  }

  @Test
  void aMessageRoundTripsWithAndWithoutAConnectCard() {
    BotId bot = seedBot();
    Conversation thread = Conversation.startDashboard(
        ConversationId.of("c_dash_" + System.nanoTime()), bot,
        WhatsappJid.ofDashboard(bot.value()), T0);
    MessageId plain = MessageId.of("p_" + System.nanoTime());
    MessageId card = MessageId.of("k_" + System.nanoTime());
    thread.appendAssistantMessage(plain, "plain", T0, MessageOrigin.PROACTIVE);
    thread.appendAssistantMessage(card, "connect", T0.plusSeconds(1), MessageOrigin.PROACTIVE,
        ActionCard.CONNECT_INSTAGRAM);
    conversations.save(thread);

    Conversation loaded = conversations.findById(thread.id()).orElseThrow();
    assertThat(loaded.messages()).hasSize(2);
    assertThat(loaded.messages().get(0).actionCard()).isEmpty();
    assertThat(loaded.messages().get(1).actionCard()).contains(ActionCard.CONNECT_INSTAGRAM);
    assertThat(loaded.messages().get(1).origin()).contains(MessageOrigin.PROACTIVE);
  }

  @Test
  void aMessageRoundTripsWithTheGoogleConnectCard() {
    BotId bot = seedBot();
    Conversation thread = Conversation.startDashboard(
        ConversationId.of("c_dash_" + System.nanoTime()), bot,
        WhatsappJid.ofDashboard(bot.value()), T0);
    thread.appendAssistantMessage(MessageId.of("g_" + System.nanoTime()), "connect google", T0,
        MessageOrigin.PROACTIVE, ActionCard.CONNECT_GOOGLE);
    conversations.save(thread);

    Conversation loaded = conversations.findById(thread.id()).orElseThrow();
    assertThat(loaded.messages().get(0).actionCard()).contains(ActionCard.CONNECT_GOOGLE);
  }

  @Test
  void aThreadIsStartedByAnythingButTheGreeting() {
    BotId greetedOnly = seedBot();
    Conversation greeting = Conversation.startDashboard(
        ConversationId.of("c_dash_" + System.nanoTime()), greetedOnly,
        WhatsappJid.ofDashboard(greetedOnly.value()), T0);
    greeting.appendAssistantMessage(MessageId.of("g_" + System.nanoTime()), "hello", T0,
        MessageOrigin.PROACTIVE, ActionCard.CONNECT_WHATSAPP);
    conversations.save(greeting);

    BotId talked = seedBot();
    Conversation chat = Conversation.startDashboard(
        ConversationId.of("c_dash_" + System.nanoTime()), talked,
        WhatsappJid.ofDashboard(talked.value()), T0);
    chat.appendAssistantMessage(MessageId.of("g_" + System.nanoTime()), "hello", T0,
        MessageOrigin.PROACTIVE, ActionCard.CONNECT_WHATSAPP);
    chat.appendUserMessage(MessageId.of("u_" + System.nanoTime()), "hi", T0.plusSeconds(1));
    conversations.save(chat);

    BotId empty = seedBot();

    assertThat(conversations.findBotsWithStartedOwnerThread(List.of(greetedOnly, talked, empty)))
        .containsExactly(talked);
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void twoConcurrentGreetingClaimsHaveExactlyOneWinner() throws Exception {
    BotId bot = seedBot();
    Conversation thread = Conversation.startDashboard(
        ConversationId.of("c_dash_" + System.nanoTime()), bot,
        WhatsappJid.ofDashboard(bot.value()), T0);
    conversations.save(thread);

    ExecutorService pool = Executors.newFixedThreadPool(4);
    try {
      List<Future<Boolean>> claims = new ArrayList<>();
      for (int i = 0; i < 4; i++) {
        Callable<Boolean> claim = () -> conversations.claimOwnerGreeting(thread.id(), T0);
        claims.add(pool.submit(claim));
      }
      int winners = 0;
      for (Future<Boolean> claim : claims) {
        if (claim.get()) {
          winners++;
        }
      }
      assertThat(winners).isEqualTo(1);
      assertThat(conversations.claimOwnerGreeting(thread.id(), T0.plusSeconds(5))).isFalse();
    } finally {
      pool.shutdownNow();
    }
  }

  private BotId seedBot() {
    UserId owner = UserId.of("u_dt_" + System.nanoTime());
    users.save(User.newSignup(owner, Email.of(owner.value() + "@example.com"), T0));
    BotId id = BotId.of("b_dt_" + System.nanoTime());
    bots.save(Bot.create(id, owner, "Luna", "personality", T0));
    return id;
  }

  @Test void greetingIsReadAfterAppendAndReload() {
    BotId bot = seedBot();
    var thread = Conversation.startDashboard(ConversationId.of("greet-" + System.nanoTime()),
        bot, WhatsappJid.ofDashboard(bot.value()), T0);
    conversations.save(thread);
    assertThat(conversations.claimOwnerGreeting(thread.id(), T0)).isTrue();
    thread.markOwnerRead(T0);
    thread.appendAssistantMessage(MessageId.of("welcome"), "hello", T0, MessageOrigin.PROACTIVE);
    conversations.saveOwnerPost(thread);
    assertThat(conversations.findById(thread.id()).orElseThrow().ownerReadAt()).contains(T0);
    assertThat(conversations.countOwnerUnread(List.of(bot))).isEmpty();
  }
}
