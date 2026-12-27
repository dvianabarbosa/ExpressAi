package com.expressai.persistence.owneremail;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.OwnerSentEmailRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerSentEmail;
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

/** Reply tracking for owner-sent emails (spec 2026-09-01-owner-mailbox-reading). Covers the
 *  round-trip of the reply/notified fields and the three read paths the reply-alert flow relies
 *  on: which bots have unreplied mail, a bot's unreplied mail since a point in time, and a
 *  conversation's replied-but-unnotified queue. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({
    OwnerSentEmailRepositoryAdapter.class,
    ConversationRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class
})
class OwnerSentEmailRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-09-01T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired OwnerSentEmailRepository repo;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private record Fixture(BotId botId, ConversationId conversationId) {}

  private Fixture seedBotAndConversation() {
    UserId ownerId = UserId.of("u_ose_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    BotId botId = BotId.of("b_ose_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
    ConversationId conversationId = ConversationId.of("c_ose_" + System.nanoTime());
    conversations.save(Conversation.start(
        conversationId, botId, WhatsappJid.of(phoneJid()), T0));
    return new Fixture(botId, conversationId);
  }

  private static long jidCounter = 0;

  private static String phoneJid() {
    return "34600" + String.format("%06d", jidCounter++) + "@s.whatsapp.net";
  }

  @Test
  void savesAndFindsByMessageIdIncludingReplyFields() {
    Fixture fx = seedBotAndConversation();
    OwnerSentEmail sent = new OwnerSentEmail(
        "msg-round-trip", fx.botId(), fx.conversationId(), "prospect@example.com", "Hola", T0);
    sent.markReplied("prospect@example.com", "Re: Hola", T0.plusSeconds(3600));
    sent.markNotified(T0.plusSeconds(7200));

    repo.save(sent);

    OwnerSentEmail found = repo.findByMessageId("msg-round-trip").orElseThrow();
    assertThat(found.messageId()).isEqualTo("msg-round-trip");
    assertThat(found.botId()).isEqualTo(fx.botId());
    assertThat(found.conversationId()).isEqualTo(fx.conversationId());
    assertThat(found.toAddress()).isEqualTo("prospect@example.com");
    assertThat(found.subject()).isEqualTo("Hola");
    assertThat(found.sentAt()).isEqualTo(T0);
    assertThat(found.isReplied()).isTrue();
    assertThat(found.repliedAt()).contains(T0.plusSeconds(3600));
    assertThat(found.replyFrom()).contains("prospect@example.com");
    assertThat(found.replySubject()).contains("Re: Hola");
    assertThat(found.isNotified()).isTrue();
    assertThat(found.notifiedAt()).contains(T0.plusSeconds(7200));
  }

  @Test
  void findByMessageIdIsEmptyForAnUnknownId() {
    assertThat(repo.findByMessageId("does-not-exist")).isEmpty();
  }

  @Test
  void botIdsWithUnrepliedSinceExcludesRepliedAndOlderRowsAndListsEachBotOnce() {
    Fixture unrepliedBot = seedBotAndConversation();
    Fixture repliedBot = seedBotAndConversation();
    Fixture oldBot = seedBotAndConversation();

    // Two unreplied emails for the same bot — must be listed once, not twice.
    repo.save(new OwnerSentEmail(
        "msg-unreplied-1", unrepliedBot.botId(), unrepliedBot.conversationId(),
        "a@example.com", "Hola", T0.plusSeconds(10)));
    repo.save(new OwnerSentEmail(
        "msg-unreplied-2", unrepliedBot.botId(), unrepliedBot.conversationId(),
        "b@example.com", "Hola", T0.plusSeconds(20)));

    // A replied email — excluded even though it is otherwise in range.
    OwnerSentEmail replied = new OwnerSentEmail(
        "msg-replied", repliedBot.botId(), repliedBot.conversationId(),
        "c@example.com", "Hola", T0.plusSeconds(10));
    replied.markReplied("c@example.com", "Re: Hola", T0.plusSeconds(100));
    repo.save(replied);

    // An unreplied email sent before `since` — excluded as too old.
    repo.save(new OwnerSentEmail(
        "msg-old", oldBot.botId(), oldBot.conversationId(),
        "d@example.com", "Hola", T0.minusSeconds(10)));

    List<BotId> result = repo.botIdsWithUnrepliedSince(T0);

    assertThat(result).containsExactly(unrepliedBot.botId());
    assertThat(repo.botIdsWithHeldReplies()).contains(repliedBot.botId());
    repo.tryMarkNotified("msg-replied", T0.plusSeconds(200));
    assertThat(repo.botIdsWithHeldReplies()).doesNotContain(repliedBot.botId());
  }

  @Test
  void findUnrepliedByBotSinceIsScopedToTheGivenBot() {
    Fixture botA = seedBotAndConversation();
    Fixture botB = seedBotAndConversation();

    repo.save(new OwnerSentEmail(
        "msg-a", botA.botId(), botA.conversationId(), "a@example.com", "Hola",
        T0.plusSeconds(10)));
    repo.save(new OwnerSentEmail(
        "msg-b", botB.botId(), botB.conversationId(), "b@example.com", "Hola",
        T0.plusSeconds(10)));

    List<OwnerSentEmail> result = repo.findUnrepliedByBotSince(botA.botId(), T0);

    assertThat(result).extracting(OwnerSentEmail::messageId).containsExactly("msg-a");
  }

  @Test
  void findUnrepliedByBotSinceExcludesRepliedAndOlderRows() {
    Fixture fx = seedBotAndConversation();

    OwnerSentEmail replied = new OwnerSentEmail(
        "msg-replied", fx.botId(), fx.conversationId(), "a@example.com", "Hola",
        T0.plusSeconds(10));
    replied.markReplied("a@example.com", "Re: Hola", T0.plusSeconds(100));
    repo.save(replied);
    repo.save(new OwnerSentEmail(
        "msg-old", fx.botId(), fx.conversationId(), "b@example.com", "Hola",
        T0.minusSeconds(10)));
    repo.save(new OwnerSentEmail(
        "msg-in-range", fx.botId(), fx.conversationId(), "c@example.com", "Hola",
        T0.plusSeconds(10)));

    List<OwnerSentEmail> result = repo.findUnrepliedByBotSince(fx.botId(), T0);

    assertThat(result).extracting(OwnerSentEmail::messageId).containsExactly("msg-in-range");
  }

  @Test
  void findRepliedUnnotifiedByConversationReturnsOnlyRepliedAndUnnotifiedOrderedByRepliedAt() {
    Fixture fx = seedBotAndConversation();

    OwnerSentEmail unreplied = new OwnerSentEmail(
        "msg-unreplied", fx.botId(), fx.conversationId(), "a@example.com", "Hola",
        T0.plusSeconds(10));
    repo.save(unreplied);

    OwnerSentEmail repliedAndNotified = new OwnerSentEmail(
        "msg-replied-notified", fx.botId(), fx.conversationId(), "b@example.com", "Hola",
        T0.plusSeconds(20));
    repliedAndNotified.markReplied("b@example.com", "Re: Hola", T0.plusSeconds(200));
    repliedAndNotified.markNotified(T0.plusSeconds(300));
    repo.save(repliedAndNotified);

    // Sent later (T0+40) but replied to sooner (T0+400) — a fresher send with a faster reply.
    OwnerSentEmail sentLaterRepliedSooner = new OwnerSentEmail(
        "msg-sent-later-replied-sooner", fx.botId(), fx.conversationId(), "c@example.com", "Hola",
        T0.plusSeconds(40));
    sentLaterRepliedSooner.markReplied("c@example.com", "Re: Hola", T0.plusSeconds(400));
    repo.save(sentLaterRepliedSooner);

    // Sent earlier (T0+30) but replied to later (T0+500) — an older send that sat unanswered
    // longer. sent_at order and replied_at order are deliberately opposite here so the test
    // fails if the query orders by sent_at instead of replied_at.
    OwnerSentEmail sentEarlierRepliedLater = new OwnerSentEmail(
        "msg-sent-earlier-replied-later", fx.botId(), fx.conversationId(), "d@example.com", "Hola",
        T0.plusSeconds(30));
    sentEarlierRepliedLater.markReplied("d@example.com", "Re: Hola", T0.plusSeconds(500));
    repo.save(sentEarlierRepliedLater);

    List<OwnerSentEmail> result = repo.findRepliedUnnotifiedByConversation(fx.conversationId());

    // Oldest-reply-first: T0+400 (sent-later-replied-sooner) comes before T0+500
    // (sent-earlier-replied-later), even though sent_at order would put them the other way.
    assertThat(result)
        .extracting(OwnerSentEmail::messageId)
        .containsExactly("msg-sent-later-replied-sooner", "msg-sent-earlier-replied-later");
  }

  /** F5: the conditional claim behind the double-notify fix. Two independent readers (the worker
   *  tick and the ingest flush) can both load the same unnotified row before either writes back;
   *  {@code tryMarkNotified} is the only thing standing between that and two WhatsApp sends for
   *  one reply. This proves the second caller loses the race instead of silently re-claiming it. */
  @Test
  void tryMarkNotifiedClaimsOnceAndTheSecondCallerLosesTheRace() {
    Fixture fx = seedBotAndConversation();
    OwnerSentEmail sent = new OwnerSentEmail(
        "msg-claim", fx.botId(), fx.conversationId(), "a@example.com", "Hola", T0);
    sent.markReplied("a@example.com", "Re: Hola", T0.plusSeconds(100));
    repo.save(sent);

    boolean firstClaim = repo.tryMarkNotified("msg-claim", T0.plusSeconds(200));
    boolean secondClaim = repo.tryMarkNotified("msg-claim", T0.plusSeconds(300));

    assertThat(firstClaim).isTrue();
    assertThat(secondClaim).isFalse();
    OwnerSentEmail found = repo.findByMessageId("msg-claim").orElseThrow();
    assertThat(found.notifiedAt())
        .as("the second (losing) call must not overwrite the first claim's timestamp")
        .contains(T0.plusSeconds(200));
  }

  @Test
  void tryMarkNotifiedReturnsFalseForAnUnknownMessageId() {
    assertThat(repo.tryMarkNotified("does-not-exist", T0)).isFalse();
  }

  @Test
  void savingTwiceForTheSameMessageIdUpdatesTheExistingRow() {
    Fixture fx = seedBotAndConversation();
    OwnerSentEmail sent = new OwnerSentEmail(
        "msg-upsert", fx.botId(), fx.conversationId(), "a@example.com", "Hola", T0);
    repo.save(sent);

    OwnerSentEmail reloaded = repo.findByMessageId("msg-upsert").orElseThrow();
    reloaded.markReplied("a@example.com", "Re: Hola", T0.plusSeconds(60));
    repo.save(reloaded);

    OwnerSentEmail found = repo.findByMessageId("msg-upsert").orElseThrow();
    assertThat(found.isReplied()).isTrue();
    assertThat(found.replyFrom()).contains("a@example.com");
  }
}
