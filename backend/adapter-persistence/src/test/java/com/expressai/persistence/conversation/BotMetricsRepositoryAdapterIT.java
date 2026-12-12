package com.expressai.persistence.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotMetricsRepository;
import com.expressai.application.port.out.BotMetricsRepository.WindowStats;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.User;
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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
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
  BotMetricsRepositoryAdapter.class,
  ConversationRepositoryAdapter.class,
  BotRepositoryAdapter.class,
  UserRepositoryAdapter.class
})
class BotMetricsRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant FROM =
      Instant.parse("2026-07-10T00:00:00Z").truncatedTo(ChronoUnit.MICROS);
  private static final Instant TO =
      Instant.parse("2026-07-17T00:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired BotMetricsRepository metrics;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private final AtomicInteger seq = new AtomicInteger();
  private BotId botId;

  @BeforeEach
  void seedBot() {
    UserId ownerId = UserId.of("u_metrics_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), FROM));
    botId = BotId.of("b_metrics_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", FROM));
  }

  private Conversation startConversation(Instant createdAt) {
    int n = seq.incrementAndGet();
    return Conversation.start(
        ConversationId.of("c_metrics_" + System.nanoTime() + "_" + n),
        botId,
        WhatsappJid.of("34600" + System.nanoTime() % 1_000_000 + n + "@s.whatsapp.net"),
        createdAt);
  }

  private MessageId msg() {
    return MessageId.of("m_metrics_" + System.nanoTime() + "_" + seq.incrementAndGet());
  }

  @Test
  void countsNewActiveAndHumanTouchedConversationsInsideTheWindow() {
    // New in window, customer wrote, bot answered alone → new + active, not human-touched.
    Conversation botOnly = startConversation(FROM.plusSeconds(100));
    botOnly.appendUserMessage(msg(), "hola", FROM.plusSeconds(101));
    botOnly.appendAssistantMessage(msg(), "¡hola!", FROM.plusSeconds(102));
    conversations.save(botOnly);

    // Old conversation, active in window, owner replied from the phone → active + human-touched.
    Conversation ownerTouched = startConversation(FROM.minusSeconds(9999));
    ownerTouched.appendUserMessage(msg(), "pedido", FROM.plusSeconds(200));
    ownerTouched.appendOwnerMessage(msg(), "ahora te digo", FROM.plusSeconds(201));
    conversations.save(ownerTouched);

    // Old conversation, active in window, operator sent a manual panel reply → human-touched.
    Conversation manualTouched = startConversation(FROM.minusSeconds(9999));
    manualTouched.appendUserMessage(msg(), "duda", FROM.plusSeconds(300));
    manualTouched.appendManualAssistantMessage(msg(), "respuesta manual", FROM.plusSeconds(301));
    conversations.save(manualTouched);

    // Entirely before the window → invisible.
    Conversation outside = startConversation(FROM.minusSeconds(9999));
    outside.appendUserMessage(msg(), "viejo", FROM.minusSeconds(9998));
    conversations.save(outside);

    // New in window but the customer never wrote → new only, not active.
    conversations.save(startConversation(FROM.plusSeconds(400)));

    List<WindowStats> stats = metrics.windowStats(List.of(botId), FROM, TO);

    assertThat(stats).hasSize(1);
    WindowStats s = stats.getFirst();
    assertThat(s.botId()).isEqualTo(botId);
    assertThat(s.newConversations()).isEqualTo(2);
    assertThat(s.activeConversations()).isEqualTo(3);
    assertThat(s.humanTouchedConversations()).isEqualTo(2);
  }

  @Test
  void emptyForBotsWithoutActivityAndForEmptyIdList() {
    assertThat(metrics.windowStats(List.of(botId), FROM, TO)).isEmpty();
    assertThat(metrics.windowStats(List.of(), FROM, TO)).isEmpty();
  }

  private Conversation ownerThread(String digits) {
    Conversation c = Conversation.start(
        ConversationId.of("c_metrics_owner_" + System.nanoTime() + "_" + seq.incrementAndGet()),
        botId, WhatsappJid.of(digits + "@s.whatsapp.net"), FROM);
    c.markOwnerAdmin();
    return c;
  }

  /** Spec 2026-09-05 v2 §4: the bot card's paused count, one grouped statement for every bot,
   *  with the same read-time rule as the list — paused, not hidden, customer threads plus owner
   *  threads whose number is not the bot's LIVE admin phone. */
  @Test
  void pausedConversationsCountsPausedVisibleCustomerAndUnlinkedOwnerThreadsOnly() {
    Bot bot = bots.findById(botId).orElseThrow();
    bot.linkAdminPhone("34600000001", FROM);
    bots.save(bot);

    Conversation pausedCustomer = startConversation(FROM);
    pausedCustomer.pauseBot(FROM.plusSeconds(1));
    conversations.save(pausedCustomer);
    conversations.save(startConversation(FROM)); // not paused
    Conversation hiddenPaused = startConversation(FROM);
    hiddenPaused.pauseBot(FROM.plusSeconds(1));
    hiddenPaused.hide(FROM.plusSeconds(2));
    conversations.save(hiddenPaused);
    Conversation linkedOwner = ownerThread("34600000001");
    linkedOwner.pauseBot(FROM.plusSeconds(1));
    conversations.save(linkedOwner);
    Conversation unlinkedOwner = ownerThread("34600000002");
    unlinkedOwner.pauseBot(FROM.plusSeconds(1));
    conversations.save(unlinkedOwner);

    assertThat(metrics.pausedConversations(List.of(botId))).containsEntry(botId, 2L);

    // With no live admin phone every owner thread is an unlinked one.
    bot.unlinkAdminPhone(FROM.plusSeconds(10));
    bots.save(bot);
    assertThat(metrics.pausedConversations(List.of(botId))).containsEntry(botId, 3L);
    // "Live" means phone AND verification stamp, exactly as Bot.hasVerifiedAdminPhone.
    bot.setAdminPhoneLink("34600000001", null);
    bots.save(bot);
    assertThat(metrics.pausedConversations(List.of(botId))).containsEntry(botId, 3L);
    assertThat(metrics.pausedConversations(List.of())).isEmpty();
  }
}
