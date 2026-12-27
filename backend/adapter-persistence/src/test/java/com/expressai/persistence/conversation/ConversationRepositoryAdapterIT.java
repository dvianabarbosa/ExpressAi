package com.expressai.persistence.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.CustomerMemory;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.MealPlannerSettings;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({ConversationRepositoryAdapter.class, BotMetricsRepositoryAdapter.class, BotRepositoryAdapter.class, UserRepositoryAdapter.class})
class ConversationRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-04-28T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired ConversationRepository conversations;
  @Autowired TestEntityManager entityManager;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;

  @BeforeEach
  void seedBot() {
    UserId ownerId = UserId.of("u_conv_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_conv_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
  }

  @Test
  void persistsEmptyConversation() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_1"), botId, jid, T0);

    conversations.save(conv);
    Conversation reloaded = conversations.findById(ConversationId.of("c_1")).orElseThrow();

    assertThat(reloaded.id()).isEqualTo(ConversationId.of("c_1"));
    assertThat(reloaded.botId()).isEqualTo(botId);
    assertThat(reloaded.jid()).isEqualTo(jid);
    assertThat(reloaded.messages()).isEmpty();
    assertThat(reloaded.createdAt()).isEqualTo(T0);
  }

  @Test
  void persistsMessagesInChronologicalOrder() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_2"), botId, jid, T0);
    conv.appendUserMessage(MessageId.of("m_1"), "hello", T0.plusSeconds(1));
    conv.appendAssistantMessage(MessageId.of("m_2"), "hi back", T0.plusSeconds(2));
    conv.appendUserMessage(MessageId.of("m_3"), "thanks", T0.plusSeconds(3));

    conversations.save(conv);
    Conversation reloaded = conversations.findById(ConversationId.of("c_2")).orElseThrow();

    assertThat(reloaded.messages())
        .extracting(Message::id, Message::role, Message::content, Message::createdAt)
        .containsExactly(
            org.assertj.core.api.Assertions.tuple(
                MessageId.of("m_1"), MessageRole.USER, "hello", T0.plusSeconds(1)),
            org.assertj.core.api.Assertions.tuple(
                MessageId.of("m_2"), MessageRole.ASSISTANT, "hi back", T0.plusSeconds(2)),
            org.assertj.core.api.Assertions.tuple(
                MessageId.of("m_3"), MessageRole.USER, "thanks", T0.plusSeconds(3)));
    assertThat(reloaded.updatedAt()).isEqualTo(T0.plusSeconds(3));
  }

  /** The burst worker stamps its reply one microsecond after the newest message it consumed, and
   *  that gap is the ONLY thing keeping a message that arrived mid-turn inside the next tail. One
   *  microsecond is not an arbitrary epsilon — it is a Postgres {@code timestamptz}'s resolution,
   *  the smallest value that survives this round trip. Anything finer collapses onto the message
   *  it has to outrank and the reply becomes an unordered tie; anything coarser widens the band in
   *  which a genuinely later message would sort BEFORE the reply and be dropped unanswered.
   *
   *  <p>Rows are appended here deliberately out of order so the reload is doing real work: what
   *  comes back is {@code ORDER BY created_at}, not insertion order. */
  @Test
  void theOneMicrosecondReplyGapSurvivesTheRoundTripAndKeepsTheMidTurnMessageInTheTail() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_gap"), botId, jid, T0);
    // Insertion order: the mid-turn arrival was saved by the request thread BEFORE the turn that
    // was already running got round to persisting its own reply — exactly the production race.
    conv.appendUserMessage(MessageId.of("m_1"), "quiero pedir", T0);
    conv.appendUserMessage(MessageId.of("m_3"), "2 marmitas de pollo", T0.plusSeconds(5));
    conv.appendAssistantMessage(MessageId.of("m_2"), "¿Qué te pongo?", T0.plusNanos(1_000));

    conversations.save(conv);
    // A genuine round trip. Without the flush/clear, findById is served from the persistence
    // context and hands back the very Instant objects Java put in — which would make this test
    // assert nothing at all about what Postgres actually stores.
    entityManager.flush();
    entityManager.clear();
    Conversation reloaded = conversations.findById(ConversationId.of("c_gap")).orElseThrow();

    assertThat(reloaded.messages()).extracting(Message::id)
        .containsExactly(MessageId.of("m_1"), MessageId.of("m_2"), MessageId.of("m_3"));
    Instant replyAt = reloaded.messages().get(1).createdAt();
    assertThat(replyAt)
        .as("the 1µs gap must not be rounded away by the database")
        .isEqualTo(T0.plusNanos(1_000))
        .isAfter(T0);

    com.expressai.application.whatsapp.BurstTail.Turn turn =
        com.expressai.application.whatsapp.BurstTail.split(reloaded.messages());
    assertThat(turn.text()).isEqualTo("2 marmitas de pollo");
    assertThat(turn.consumedThrough()).isEqualTo(T0.plusSeconds(5));
  }

  @Test
  void persistsManualAssistantMessagesWithFlag() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_manual"), botId, jid, T0);
    conv.appendManualAssistantMessage(MessageId.of("m_1"), "human reply", T0.plusSeconds(1));

    conversations.save(conv);
    Conversation reloaded = conversations.findById(ConversationId.of("c_manual")).orElseThrow();

    assertThat(reloaded.messages())
        .extracting(Message::role, Message::content, Message::manualReply)
        .containsExactly(
            org.assertj.core.api.Assertions.tuple(
                MessageRole.ASSISTANT, "human reply", true));
  }

  @Test
  void findByBotIdAndJidLooksUpUniqueThread() {
    WhatsappJid alice = WhatsappJid.of("5511111111111@s.whatsapp.net");
    WhatsappJid bob = WhatsappJid.of("5522222222222@s.whatsapp.net");
    conversations.save(Conversation.start(ConversationId.of("c_a"), botId, alice, T0));
    conversations.save(Conversation.start(ConversationId.of("c_b"), botId, bob, T0));

    Conversation aliceConv = conversations.findByBotIdAndJid(botId, alice).orElseThrow();
    assertThat(aliceConv.id()).isEqualTo(ConversationId.of("c_a"));
    assertThat(conversations.findByBotIdAndJid(
        botId, WhatsappJid.of("5599999999999@s.whatsapp.net"))).isEmpty();
  }

  @Test
  void findByBotIdAndKindFindsTheAdminThreadAndIsEmptyWhenNone() {
    WhatsappJid alice = WhatsappJid.of("5511111111111@s.whatsapp.net");
    Conversation customer = Conversation.start(ConversationId.of("c_cust"), botId, alice, T0);
    conversations.save(customer);

    assertThat(conversations.findByBotIdAndKind(botId, ConversationKind.OWNER_ADMIN)).isEmpty();

    WhatsappJid ownerJid = WhatsappJid.of("5522222222222@s.whatsapp.net");
    Conversation admin = Conversation.start(ConversationId.of("c_admin"), botId, ownerJid, T0);
    admin.markOwnerAdmin();
    conversations.save(admin);

    Conversation reloaded =
        conversations.findByBotIdAndKind(botId, ConversationKind.OWNER_ADMIN).orElseThrow();
    assertThat(reloaded.id()).isEqualTo(ConversationId.of("c_admin"));
  }

  /** The unlink path (spec 2026-09-05) must reach EVERY owner thread on the bot, not just the
   *  newest one {@code findByBotIdAndKind} returns — and, like it, must see OWNER_ADMIN rows at
   *  all, which every other collection query here deliberately excludes. */
  @Test
  void findAllByBotIdAndKindReturnsEveryOwnerAdminRowAndNoCustomerRow() {
    Conversation customer = Conversation.start(ConversationId.of("c_cust"), botId,
        WhatsappJid.of("5511111111111@s.whatsapp.net"), T0);
    conversations.save(customer);
    Conversation oldAdmin = Conversation.start(ConversationId.of("c_admin_old"), botId,
        WhatsappJid.of("5533333333333@s.whatsapp.net"), T0);
    oldAdmin.markOwnerAdmin();
    conversations.save(oldAdmin);
    Conversation newAdmin = Conversation.start(ConversationId.of("c_admin_new"), botId,
        WhatsappJid.of("5544444444444@s.whatsapp.net"), T0.plusSeconds(10));
    newAdmin.markOwnerAdmin();
    conversations.save(newAdmin);

    assertThat(conversations.findAllByBotIdAndKind(botId, ConversationKind.OWNER_ADMIN))
        .extracting(c -> c.id().value())
        .containsExactly("c_admin_new", "c_admin_old");
    assertThat(conversations.findAllByBotIdAndKind(botId, ConversationKind.CUSTOMER))
        .extracting(c -> c.id().value())
        .containsExactly("c_cust");
  }

  /** F1: unlinking a bot's admin phone and relinking a different one leaves two OWNER_ADMIN rows
   *  for the same bot — {@code Conversation.markOwnerAdmin} is sticky and unlink never clears it.
   *  The Spring Data derived finder this used to be (returning {@code Optional}) throws
   *  {@code IncorrectResultSizeDataAccessException} on two rows; this proves the fix instead
   *  returns the most recently updated one, deterministically, with no exception. */
  @Test
  void findByBotIdAndKindReturnsTheNewestWhenTwoOwnerAdminRowsExist() {
    WhatsappJid oldOwnerJid = WhatsappJid.of("5533333333333@s.whatsapp.net");
    Conversation oldAdmin = Conversation.start(ConversationId.of("c_admin_old"), botId, oldOwnerJid, T0);
    oldAdmin.markOwnerAdmin();
    conversations.save(oldAdmin);

    WhatsappJid newOwnerJid = WhatsappJid.of("5544444444444@s.whatsapp.net");
    Conversation newAdmin =
        Conversation.start(ConversationId.of("c_admin_new"), botId, newOwnerJid, T0.plusSeconds(10));
    newAdmin.markOwnerAdmin();
    conversations.save(newAdmin);
    entityManager.flush();
    entityManager.clear();

    Conversation reloaded =
        conversations.findByBotIdAndKind(botId, ConversationKind.OWNER_ADMIN).orElseThrow();
    assertThat(reloaded.id()).isEqualTo(ConversationId.of("c_admin_new"));
  }

  @Test
  void findByBotIdReturnsAllThreads() {
    WhatsappJid alice = WhatsappJid.of("5511111111111@s.whatsapp.net");
    WhatsappJid bob = WhatsappJid.of("5522222222222@s.whatsapp.net");
    conversations.save(Conversation.start(ConversationId.of("c_x"), botId, alice, T0));
    conversations.save(Conversation.start(ConversationId.of("c_y"), botId, bob, T0));

    assertThat(conversations.findByBotId(botId))
        .extracting(Conversation::id)
        .containsExactlyInAnyOrder(ConversationId.of("c_x"), ConversationId.of("c_y"));
  }

  @Test
  void findPausedByBotIdReturnsOnlyPausedThreads() {
    WhatsappJid alice = WhatsappJid.of("5511111111111@s.whatsapp.net");
    WhatsappJid bob = WhatsappJid.of("5522222222222@s.whatsapp.net");
    Conversation paused = Conversation.start(ConversationId.of("c_paused"), botId, alice, T0);
    paused.pauseBot(T0);
    conversations.save(paused);
    conversations.save(Conversation.start(ConversationId.of("c_running"), botId, bob, T0));

    assertThat(conversations.findPausedByBotId(botId))
        .extracting(Conversation::id)
        .containsExactly(ConversationId.of("c_paused"));
  }

  @Test
  void findPausedByBotIdIsScopedToTheBot() {
    UserId otherOwner = UserId.of("u_other_" + System.nanoTime());
    users.save(User.newSignup(otherOwner, Email.of(otherOwner.value() + "@example.com"), T0));
    BotId otherBot = BotId.of("b_other_" + System.nanoTime());
    bots.save(Bot.create(otherBot, otherOwner, "Other", "personality", T0));

    Conversation mine = Conversation.start(
        ConversationId.of("c_mine"), botId,
        WhatsappJid.of("5511111111111@s.whatsapp.net"), T0);
    mine.pauseBot(T0);
    conversations.save(mine);
    Conversation theirs = Conversation.start(
        ConversationId.of("c_theirs"), otherBot,
        WhatsappJid.of("5522222222222@s.whatsapp.net"), T0);
    theirs.pauseBot(T0);
    conversations.save(theirs);

    assertThat(conversations.findPausedByBotId(botId))
        .extracting(Conversation::id)
        .containsExactly(ConversationId.of("c_mine"));
  }

  @Test
  void deleteAllByBotIdRemovesEveryConversation() {
    conversations.save(Conversation.start(
        ConversationId.of("c_p"), botId, WhatsappJid.of("5511111111111@s.whatsapp.net"), T0));
    conversations.save(Conversation.start(
        ConversationId.of("c_q"), botId, WhatsappJid.of("5522222222222@s.whatsapp.net"), T0));

    conversations.deleteAllByBotId(botId);

    assertThat(conversations.findByBotId(botId)).isEmpty();
  }

  @Test
  void persistsBotPausedAtRoundTrip() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_pause"), botId, jid, T0);
    conv.pauseBot(T0.plusSeconds(120));
    conversations.save(conv);

    Conversation reloaded = conversations.findById(ConversationId.of("c_pause")).orElseThrow();
    assertThat(reloaded.isBotPaused()).isTrue();
    assertThat(reloaded.botPausedAt()).contains(T0.plusSeconds(120));

    reloaded.resumeBot(T0.plusSeconds(180));
    conversations.save(reloaded);

    Conversation again = conversations.findById(ConversationId.of("c_pause")).orElseThrow();
    assertThat(again.isBotPaused()).isFalse();
    assertThat(again.botPausedAt()).isEmpty();
  }

  /** Spec 2026-09-09: the muted-contact pause flag survives the round trip, and a
   *  contact-paused thread is NOT in the paused list the bare /bot command resumes. */
  @Test
  void pausedByContactRoundTripsAndIsExcludedFromThePausedList() {
    Instant t0 = Instant.parse("2026-09-09T10:00:00Z");
    Conversation muted = Conversation.start(ConversationId.of("c_pbc_1"), botId,
        WhatsappJid.of("34600000001@s.whatsapp.net"), t0);
    muted.pauseForContact(t0);
    conversations.save(muted);
    Conversation handoff = Conversation.start(ConversationId.of("c_pbc_2"), botId,
        WhatsappJid.of("34600000002@s.whatsapp.net"), t0);
    handoff.pauseBot(t0);
    conversations.save(handoff);

    Conversation reloaded = conversations.findById(ConversationId.of("c_pbc_1")).orElseThrow();
    assertThat(reloaded.isPausedByContact()).isTrue();
    assertThat(reloaded.isBotPaused()).isTrue();

    List<Conversation> paused = conversations.findPausedByBotId(botId);
    assertThat(paused).extracting(c -> c.id().value()).containsExactly("c_pbc_2");
  }

  @Test
  void findBotIdResolvesOwnerWithoutHydratingMessages() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_owner"), botId, jid, T0);
    conv.appendUserMessage(MessageId.of("m_o1"), "hi", T0.plusSeconds(1));
    conversations.save(conv);

    assertThat(conversations.findBotId(ConversationId.of("c_owner"))).contains(botId);
    assertThat(conversations.findBotId(ConversationId.of("nope"))).isEmpty();
  }

  @Test
  void findMessagesReturnsMostRecentPageInChronologicalOrder() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_page"), botId, jid, T0);
    for (int i = 1; i <= 5; i++) {
      conv.appendUserMessage(MessageId.of("m_" + i), "msg " + i, T0.plusSeconds(i));
    }
    conversations.save(conv);

    // Latest page (before = null) returns the newest `limit` messages, oldest→newest.
    assertThat(conversations.findMessages(ConversationId.of("c_page"), 2, null))
        .extracting(Message::id)
        .containsExactly(MessageId.of("m_4"), MessageId.of("m_5"));

    // Paging upward with `before` returns the previous window, still chronological.
    assertThat(conversations.findMessages(ConversationId.of("c_page"), 2, T0.plusSeconds(4)))
        .extracting(Message::id)
        .containsExactly(MessageId.of("m_2"), MessageId.of("m_3"));

    // A page larger than the history simply returns everything.
    assertThat(conversations.findMessages(ConversationId.of("c_page"), 50, null))
        .extracting(Message::id)
        .containsExactly(
            MessageId.of("m_1"), MessageId.of("m_2"), MessageId.of("m_3"),
            MessageId.of("m_4"), MessageId.of("m_5"));
  }

  @Test
  void persistsMealPlannerJsonbRoundTrip() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_meal"), botId, jid, T0);
    // Exercises the java.time fields (Instant, LocalDate) through the Hibernate/Jackson jsonb
    // mapping — the part a plain-string record wouldn't cover.
    MealPlannerSettings settings = new MealPlannerSettings(
        true, T0, "sin gluten", List.of("champiñones"), List.of("lentejas"), 2,
        "THURSDAY", "cenas ligeras", "SUNDAY", 18, LocalDate.parse("2026-04-26"));
    conv.updateMealPlanner(settings, T0.plusSeconds(1));
    conversations.save(conv);

    Conversation reloaded = conversations.findById(ConversationId.of("c_meal")).orElseThrow();
    assertThat(reloaded.mealPlanner()).contains(settings);

    // Opting out persists too and preserves the profile.
    reloaded.updateMealPlanner(settings.optedOut(), T0.plusSeconds(2));
    conversations.save(reloaded);
    Conversation again = conversations.findById(ConversationId.of("c_meal")).orElseThrow();
    assertThat(again.mealPlanner().orElseThrow().enabled()).isFalse();
    assertThat(again.mealPlanner().orElseThrow().dietaryRestrictions()).isEqualTo("sin gluten");
  }

  @Test
  void persistsCustomerMemoryJsonbRoundTrip() {
    ConversationId id = ConversationId.of("c_mem_" + System.nanoTime());
    Conversation conv = Conversation.start(
        id, botId, WhatsappJid.of("34600111222@s.whatsapp.net"), T0);
    conv.rememberFact("delivery address", "Calle Alicante 18, 3B", T0.plusSeconds(1));
    conv.rememberFact("allergies", "nuts", T0.plusSeconds(2));
    conversations.save(conv);
    entityManager.flush();
    entityManager.clear();

    Conversation reloaded = conversations.findById(id).orElseThrow();

    CustomerMemory memory = reloaded.customerMemory().orElseThrow();
    assertThat(memory.facts()).extracting(CustomerMemory.Fact::key)
        .containsExactly("delivery address", "allergies");
    assertThat(memory.valueOf("delivery address")).contains("Calle Alicante 18, 3B");
    assertThat(memory.facts().get(1).updatedAt()).isEqualTo(T0.plusSeconds(2));

    // Reset clears it and the null round-trips too.
    reloaded.resetAiContext(T0.plusSeconds(10));
    conversations.save(reloaded);
    entityManager.flush();
    entityManager.clear();
    assertThat(conversations.findById(id).orElseThrow().customerMemory()).isEmpty();
  }

  @Test
  void findWithMealPlannerEnabledReturnsOnlySubscribedConversations() {
    MealPlannerSettings subscribed = new MealPlannerSettings(
        true, T0, null, null, null, null, "THURSDAY", null, null, null, null);
    Conversation active = Conversation.start(
        ConversationId.of("c_mp_on"), botId, WhatsappJid.of("5511111111111@s.whatsapp.net"), T0);
    active.updateMealPlanner(subscribed, T0);
    Conversation optedOut = Conversation.start(
        ConversationId.of("c_mp_off"), botId, WhatsappJid.of("5522222222222@s.whatsapp.net"), T0);
    optedOut.updateMealPlanner(subscribed.optedOut(), T0);
    Conversation neverEngaged = Conversation.start(
        ConversationId.of("c_mp_none"), botId, WhatsappJid.of("5533333333333@s.whatsapp.net"), T0);
    conversations.save(active);
    conversations.save(optedOut);
    conversations.save(neverEngaged);

    assertThat(conversations.findWithMealPlannerEnabled(botId))
        .extracting(Conversation::id)
        .containsExactly(ConversationId.of("c_mp_on"));
  }

  @Test
  void appendingNewMessagesPersistsOnlyTheDelta() {
    WhatsappJid jid = WhatsappJid.of("5511999999999@s.whatsapp.net");
    Conversation conv = Conversation.start(ConversationId.of("c_3"), botId, jid, T0);
    conv.appendUserMessage(MessageId.of("m_a"), "first", T0.plusSeconds(1));
    conversations.save(conv);

    Conversation reloaded = conversations.findById(ConversationId.of("c_3")).orElseThrow();
    reloaded.appendAssistantMessage(MessageId.of("m_b"), "second", T0.plusSeconds(2));
    conversations.save(reloaded);

    Conversation again = conversations.findById(ConversationId.of("c_3")).orElseThrow();
    assertThat(again.messages())
        .extracting(Message::id)
        .containsExactly(MessageId.of("m_a"), MessageId.of("m_b"));
  }

  @Test
  void contactNameRoundTrips() {
    ConversationId id = ConversationId.of("c_name_" + System.nanoTime());
    Conversation conv = Conversation.start(id, botId,
        WhatsappJid.of("34600" + (System.nanoTime() % 1_000_000) + "@s.whatsapp.net"), T0);
    conv.updateContactName("Marta", T0.plusSeconds(1));
    conversations.save(conv);
    entityManager.flush();
    entityManager.clear();

    assertThat(conversations.findById(id).orElseThrow().contactName()).contains("Marta");
  }

  @Test
  void findRecentActivityListsCustomerThreadsByLastInboundWithoutHydratingMessages() {
    WhatsappJid jidA = WhatsappJid.of("34600" + (System.nanoTime() % 1_000_000) + "@s.whatsapp.net");
    WhatsappJid jidB = WhatsappJid.of("34601" + (System.nanoTime() % 1_000_000) + "@s.whatsapp.net");
    WhatsappJid jidOwner = WhatsappJid.of("34602" + (System.nanoTime() % 1_000_000) + "@s.whatsapp.net");
    Conversation a = Conversation.start(ConversationId.of("c_act_a_" + System.nanoTime()), botId, jidA, T0);
    a.updateContactName("Marta", T0);
    a.appendUserMessage(MessageId.of("m_a1_" + System.nanoTime()), "hola", T0.plusSeconds(10));
    a.appendAssistantMessage(MessageId.of("m_a2_" + System.nanoTime()), "hola!", T0.plusSeconds(11));
    a.markReadByOwner(T0.plusSeconds(20));
    Conversation b = Conversation.start(ConversationId.of("c_act_b_" + System.nanoTime()), botId, jidB, T0);
    b.appendUserMessage(MessageId.of("m_b1_" + System.nanoTime()), "menú?", T0.plusSeconds(30));
    b.pauseBot(T0.plusSeconds(31));
    Conversation owner = Conversation.start(ConversationId.of("c_act_o_" + System.nanoTime()), botId, jidOwner, T0);
    owner.markOwnerAdmin();
    owner.appendUserMessage(MessageId.of("m_o1_" + System.nanoTime()), "estado?", T0.plusSeconds(40));
    conversations.save(a);
    conversations.save(b);
    conversations.save(owner);
    entityManager.flush();
    entityManager.clear();

    List<ConversationRepository.ConversationActivity> rows =
        conversations.findRecentActivity(botId, T0, 10);

    assertThat(rows).extracting(r -> r.id()).containsExactly(b.id(), a.id());
    ConversationRepository.ConversationActivity first = rows.get(0);
    assertThat(first.botPaused()).isTrue();
    assertThat(first.unread()).isTrue();
    assertThat(first.contactName()).isNull();
    ConversationRepository.ConversationActivity second = rows.get(1);
    assertThat(second.contactName()).isEqualTo("Marta");
    assertThat(second.unread()).isFalse();
    assertThat(second.lastInboundAt()).isEqualTo(T0.plusSeconds(10));
    assertThat(conversations.findRecentActivity(botId, T0.plusSeconds(25), 10))
        .extracting(r -> r.id()).containsExactly(b.id());
    assertThat(conversations.findRecentActivity(botId, T0, 1)).hasSize(1);
  }

  private Conversation ownerThread(String id, String digits, Instant at) {
    Conversation c = Conversation.start(
        ConversationId.of(id), botId, WhatsappJid.of(digits + "@s.whatsapp.net"), at);
    c.markOwnerAdmin();
    return c;
  }

  /** Spec 2026-09-05 v2 §1/§4 in ONE predicate: the list, the /bot resume-all and the paused
   *  count all see the same rows — not hidden, and either a customer thread or an owner
   *  thread whose number is not the bot's LIVE admin phone. "Live" means admin_phone AND
   *  admin_phone_verified_at are both set, exactly as Bot.hasVerifiedAdminPhone. */
  @Test
  void visibleAndPausedListsIncludeOwnerThreadsWhoseNumberIsNotTheLiveAdminPhone() {
    Bot bot = bots.findById(botId).orElseThrow();
    bot.linkAdminPhone("5511000000001", T0);
    bots.save(bot);
    Conversation customer = Conversation.start(ConversationId.of("c_v_cust"), botId,
        WhatsappJid.of("5511999999999@s.whatsapp.net"), T0);
    customer.pauseBot(T0.plusSeconds(1));
    conversations.save(customer);
    Conversation hidden = Conversation.start(ConversationId.of("c_v_hidden"), botId,
        WhatsappJid.of("5511888888888@s.whatsapp.net"), T0);
    hidden.pauseBot(T0.plusSeconds(1));
    hidden.hide(T0.plusSeconds(2));
    conversations.save(hidden);
    Conversation linkedOwner = ownerThread("c_v_owner_linked", "5511000000001", T0);
    linkedOwner.pauseBot(T0.plusSeconds(1));
    conversations.save(linkedOwner);
    Conversation unlinkedOwner = ownerThread("c_v_owner_old", "5511000000002", T0);
    unlinkedOwner.pauseBot(T0.plusSeconds(1));
    conversations.save(unlinkedOwner);

    assertThat(conversations.findVisibleByBotId(botId)).extracting(c -> c.id().value())
        .containsExactlyInAnyOrder("c_v_cust", "c_v_owner_old");
    assertThat(conversations.findPausedByBotId(botId)).extracting(c -> c.id().value())
        .containsExactlyInAnyOrder("c_v_cust", "c_v_owner_old");

    // A phone without its verification stamp is not a live line: that thread is unlinked too.
    bot.setAdminPhoneLink("5511000000001", null);
    bots.save(bot);
    assertThat(conversations.findVisibleByBotId(botId)).extracting(c -> c.id().value())
        .containsExactlyInAnyOrder("c_v_cust", "c_v_owner_linked", "c_v_owner_old");

    bot.unlinkAdminPhone(T0.plusSeconds(10));
    bots.save(bot);
    assertThat(conversations.findPausedByBotId(botId)).extracting(c -> c.id().value())
        .containsExactlyInAnyOrder("c_v_cust", "c_v_owner_linked", "c_v_owner_old");
  }

  /** The unlink teardown clears memory and stamps the two markers — no full-row save that could
   *  clobber an in-flight owner turn, no updatedAt bump, messages untouched. Idempotent. */
  @Test
  void checkpointAndMarkReadLeavesBubblesAndActivityUntouched() {
    Conversation conv = ownerThread("c_ckpt", "5511000000003", T0);
    conv.appendUserMessage(MessageId.of("m_ckpt_1"), "métricas?", T0.plusSeconds(5));
    conversations.save(conv);
    Instant at = T0.plusSeconds(60);

    conversations.checkpointAndMarkRead(ConversationId.of("c_ckpt"), at);
    conversations.checkpointAndMarkRead(ConversationId.of("c_ckpt"), at);
    conversations.checkpointAndMarkRead(ConversationId.of("c_missing"), at);

    Conversation reloaded = conversations.findById(ConversationId.of("c_ckpt")).orElseThrow();
    assertThat(reloaded.contextCheckpointAt()).contains(at);
    assertThat(reloaded.ownerLastReadAt()).contains(at);
    assertThat(reloaded.hasUnreadForOwner()).isFalse();
    assertThat(reloaded.recentMessagesForAiContext(10)).isEmpty();
    assertThat(reloaded.messages()).hasSize(1);
    assertThat(reloaded.updatedAt()).isEqualTo(T0.plusSeconds(5));
    assertThat(reloaded.isOwnerAdmin()).isTrue();
  }

  @Autowired com.expressai.application.port.out.BotMetricsRepository metrics;

  @Test void twentyManagerMessagesDoNotChangeCustomerOrInboxCounts() {
    UserId other = UserId.of("other");
    BotId sibling = BotId.of("other-bot");
    users.save(User.newSignup(other, Email.of("other@example.test"), T0));
    bots.save(Bot.create(sibling, other, "Other", "p", T0));
    Conversation customer = Conversation.start(ConversationId.of("visitor"), sibling,
        WhatsappJid.of("34555@s.whatsapp.net"), T0);
    customer.appendUserMessage(MessageId.of("visitor-msg"), "hi", T0);
    conversations.save(customer);
    Conversation thread = Conversation.startManager(ConversationId.of("mgr"), botId,
        WhatsappJid.ofManager("34555"), T0);
    for (int i = 1; i <= 20; i++) {
      thread.appendUserMessage(MessageId.of("mgr-" + i), "question", T0.plusSeconds(i));
    }
    thread.pauseBot(T0.plusSeconds(21));
    conversations.save(thread);
    entityManager.flush();
    entityManager.clear();
    assertThat(conversations.findById(thread.id()).orElseThrow().isManager()).isTrue();
    assertThat(conversations.findVisibleByBotId(botId)).isEmpty();
    assertThat(conversations.findPausedByBotId(botId)).isEmpty();
    assertThat(conversations.findByBotId(botId)).isEmpty();
    assertThat(conversations.findAllByBotIdAndKind(botId, ConversationKind.OWNER_ADMIN)).isEmpty();
    assertThat(metrics.pausedConversations(List.of(botId))).isEmpty();
    assertThat(metrics.windowStats(List.of(botId, sibling), T0, T0.plusSeconds(60)))
        .extracting(row -> row.botId()).containsExactly(sibling);
    Number count = (Number) entityManager.getEntityManager().createNativeQuery(
        "SELECT count(*) FROM assistant_activity WHERE bot_id = :id")
        .setParameter("id", botId.value()).getSingleResult();
    assertThat(count.longValue()).isZero();
  }

  @Test void delayedReplyAndAlertCannotRestoreResetMemory() {
    var thread = Conversation.startManager(ConversationId.of("reset-race"), botId,
        WhatsappJid.ofManager("34555"), T0);
    thread.rememberFact("old", "private", T0);
    conversations.save(thread);
    entityManager.flush();
    entityManager.clear();
    var turn = conversations.findById(thread.id()).orElseThrow();
    var alert = conversations.findById(thread.id()).orElseThrow();
    thread.resetAiContext(T0.plusSeconds(5));
    conversations.save(thread);
    turn.rememberFact("late", "stale", T0.plusSeconds(6));
    turn.appendAssistantMessage(MessageId.of("late-turn"), "reply", T0.plusSeconds(6));
    conversations.saveOwnerPost(turn);
    alert.appendAssistantMessage(MessageId.of("late-alert"), "alert", T0.plusSeconds(7));
    conversations.saveOwnerPost(alert);
    entityManager.flush();
    entityManager.clear();
    var actual = conversations.findById(thread.id()).orElseThrow();
    assertThat(actual.customerMemory()).isEmpty();
    assertThat(actual.contextCheckpointAt()).contains(T0.plusSeconds(5));
    assertThat(actual.messages()).extracting(Message::content).containsExactly("reply", "alert");
    actual.rememberFact("current", "new", T0.plusSeconds(8));
    conversations.saveOwnerPost(actual);
    entityManager.flush();
    entityManager.clear();
    assertThat(conversations.findById(thread.id()).orElseThrow().customerMemory()
        .orElseThrow().valueOf("current")).contains("new");
  }

  @Test void legacyCheckpointRemovesOwnerFactsFromCustomerPrompt() {
    var thread = ownerThread("migrated", "34555", T0);
    thread.rememberFact("private", "owner", T0);
    conversations.save(thread);
    conversations.checkpointAndMarkRead(thread.id(), T0.plusSeconds(1));
    var customer = conversations.findById(thread.id()).orElseThrow();
    assertThat(customer.customerMemoryPromptSection()).isNull();
  }
}
