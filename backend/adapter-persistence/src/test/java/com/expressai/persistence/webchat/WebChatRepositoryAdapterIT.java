package com.expressai.persistence.webchat;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.WebChatRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.User;
import com.expressai.domain.entity.WebChatMessage;
import com.expressai.domain.entity.WebChatMessage.Direction;
import com.expressai.domain.entity.WebChatMessage.ForwardState;
import com.expressai.domain.entity.WebChatSession;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.WebChatSessionId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

/** Default @DataJpaTest rollback: nothing here needs its own transaction, and rolling back keeps
 *  this class's users out of platform-wide queries other ITs assert on. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({WebChatRepositoryAdapter.class, BotRepositoryAdapter.class, UserRepositoryAdapter.class})
class WebChatRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 = Instant.parse("2026-09-25T10:00:00Z");

  @Autowired WebChatRepository chats;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;
  private WebChatSessionId sessionId;

  @BeforeEach
  void seed() {
    UserId userId = UserId.of("u_wc_" + System.nanoTime());
    users.save(User.newSignup(userId, Email.of(userId.value() + "@example.com"), T0));
    botId = BotId.of("b_wc_" + System.nanoTime());
    bots.save(Bot.create(botId, userId, "ExpressAi", "p", T0));
    sessionId = WebChatSessionId.of("s_wc_" + System.nanoTime());
    chats.saveSession(
        new WebChatSession(sessionId, botId, "K7QD", "Ana", "ctx", T0, T0, null, null));
  }

  private WebChatMessage visitor(String text, Instant at) {
    return chats.append(WebChatMessage.visitor(sessionId, botId, text, at, true));
  }

  @Test
  void sessionsRoundTripAndAreScopedToTheirBot() {
    WebChatSession found = chats.findSession(botId, sessionId).orElseThrow();
    assertThat(found.code()).isEqualTo("K7QD");
    assertThat(found.visitorName()).isEqualTo("Ana");
    assertThat(found.context()).isEqualTo("ctx");

    chats.saveSession(found.visitorWrote(T0.plusSeconds(5)).alerted(T0.plusSeconds(5)));
    WebChatSession updated = chats.findSession(botId, sessionId).orElseThrow();
    assertThat(updated.lastVisitorAt()).isEqualTo(T0.plusSeconds(5));
    assertThat(updated.alertedAt()).isEqualTo(T0.plusSeconds(5));

    assertThat(chats.findSession(BotId.of("other-bot"), sessionId)).isEmpty();
  }

  @Test
  void codeUniquenessIsCheckedPerBotWithinTheSpan() {
    assertThat(chats.codeInUseSince(botId, "K7QD", T0.minusSeconds(60))).isTrue();
    assertThat(chats.codeInUseSince(botId, "K7QD", T0.plusSeconds(60))).isFalse();
    assertThat(chats.codeInUseSince(botId, "ZZZZ", T0.minusSeconds(60))).isFalse();
  }

  @Test
  void appendAssignsIncreasingSeqAndPollingReturnsOnlyNewerRows() {
    WebChatMessage first = visitor("hi", T0);
    WebChatMessage reply = chats.append(WebChatMessage.agent(sessionId, botId, "hello!", T0));
    WebChatMessage second = visitor("pricing?", T0.plusSeconds(1));

    assertThat(first.seq()).isNotNull();
    assertThat(reply.seq()).isGreaterThan(first.seq());
    assertThat(second.seq()).isGreaterThan(reply.seq());
    assertThat(chats.findAfter(sessionId, first.seq()))
        .extracting(WebChatMessage::direction, WebChatMessage::text)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(Direction.AGENT, "hello!"),
            org.assertj.core.groups.Tuple.tuple(Direction.VISITOR, "pricing?"));
    assertThat(chats.firstVisitorSeq(sessionId)).contains(first.seq());
    assertThat(chats.countVisitorMessages(sessionId)).isEqualTo(2);
    assertThat(chats.countVisitorMessagesSince(botId, T0.plusSeconds(1))).isEqualTo(1);
  }

  @Test
  void theClaimIsWonOnceAndTheWamidRoutesTheReplyBack() {
    WebChatMessage row = visitor("hi", T0);
    assertThat(chats.findHeld(botId)).extracting(WebChatMessage::seq).containsExactly(row.seq());

    assertThat(chats.claimForSend(row.seq())).isTrue();
    assertThat(chats.claimForSend(row.seq())).isFalse();
    assertThat(chats.findHeld(botId)).isEmpty();

    chats.markSent(row.seq(), "wamid.F1");
    WebChatMessage sent = chats.findByForwardWamid(botId, "wamid.F1").orElseThrow();
    assertThat(sent.seq()).isEqualTo(row.seq());
    assertThat(sent.forwardState()).isEqualTo(ForwardState.SENT);
    assertThat(chats.findByForwardWamid(BotId.of("other-bot"), "wamid.F1")).isEmpty();
  }

  @Test
  void failedAndExpiredRowsLeaveTheHeldQueue() {
    WebChatMessage a = visitor("a", T0);
    WebChatMessage b = visitor("b", T0);

    chats.markExpired(a.seq());
    chats.claimForSend(b.seq());
    chats.markFailed(b.seq());

    assertThat(chats.findHeld(botId)).isEmpty();
    assertThat(chats.findAfter(sessionId, 0)).extracting(WebChatMessage::forwardState)
        .containsExactly(ForwardState.EXPIRED, ForwardState.FAILED);
  }
}
