package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ListBotConversationsUseCase;
import com.expressai.application.port.in.ListBotConversationsUseCase.Listed;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Spec 2026-09-05-unlink-and-paused-visibility v2 §1: visibility of owner threads is derived at
 *  read time from the LIVE admin phone, the way the ingest router already decides admin access —
 *  the kind itself stays sticky. */
@ExtendWith(MockitoExtension.class)
class ListBotConversationsServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-05T20:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final UserId STRANGER = UserId.of("u-2");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final String LINKED = "34670111222";

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;

  private ListBotConversationsUseCase service;

  @BeforeEach
  void setUp() {
    service = new ListBotConversationsService(bots, conversations);
  }

  private static Conversation customer(String id) {
    return Conversation.start(ConversationId.of(id), BOT_ID,
        WhatsappJid.of("34600000" + id.hashCode() % 1000 + "@s.whatsapp.net"), NOW);
  }

  private static Conversation ownerThread(String id, String digits) {
    Conversation c = Conversation.start(
        ConversationId.of(id), BOT_ID, WhatsappJid.of(digits + "@s.whatsapp.net"), NOW);
    c.markOwnerAdmin();
    return c;
  }

  private Bot bot(String adminPhone) {
    Bot bot = Bot.create(BOT_ID, OWNER, "Helper", "Friendly", NOW.minusSeconds(86400));
    if (adminPhone != null) {
      bot.linkAdminPhone(adminPhone, NOW.minusSeconds(600));
    }
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    return bot;
  }

  /** Which owner threads are visible is decided by ONE repository predicate shared with the
   *  paused count and the /bot resume-all (ConversationRepositoryAdapterIT proves it against
   *  the live admin phone). Here: every OWNER_ADMIN row that predicate returns is, by
   *  construction, an unlinked one, and is flagged so the dashboard can label it. */
  @Test
  void flagsTheOwnerAdminRowsTheRepositoryReturnsAsOwnerThreads() {
    bot(LINKED);
    Conversation cust = customer("c-cust");
    Conversation unlinked = ownerThread("c-owner-old", "34670999888");
    unlinked.pauseBot(NOW.minusSeconds(60));
    when(conversations.findVisibleByBotId(BOT_ID)).thenReturn(List.of(cust, unlinked));

    List<Listed> listed = service.list(OWNER, BOT_ID);

    assertThat(listed)
        .extracting(l -> l.conversation().id().value(), Listed::ownerThread)
        .containsExactly(tuple("c-cust", false), tuple("c-owner-old", true));
    // The kind is untouched: the row is visible, not reclassified.
    assertThat(unlinked.isOwnerAdmin()).isTrue();
    assertThat(unlinked.isBotPaused()).isTrue();
  }

  @Test
  void listByANonOwnerIsRejected() {
    bot(LINKED);

    assertThatThrownBy(() -> service.list(STRANGER, BOT_ID))
        .isInstanceOf(BotOwnershipException.class);
  }
}
