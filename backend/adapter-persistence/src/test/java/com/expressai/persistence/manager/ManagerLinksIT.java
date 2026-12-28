package com.expressai.persistence.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.in.BotContactsUseCase;
import com.expressai.application.port.in.CatalogProductsUseCase;
import com.expressai.application.port.in.ClearBotConversationsUseCase;
import com.expressai.application.port.in.ConfigureAutomationUseCase;
import com.expressai.application.port.in.DismissSupervisionUseCase;
import com.expressai.application.port.in.ExecuteOwnerActionUseCase;
import com.expressai.application.port.in.FetchConversationMediaUseCase;
import com.expressai.application.port.in.GetAccountBillingUseCase;
import com.expressai.application.port.in.GetBatchPreorderStatusUseCase;
import com.expressai.application.port.in.GetBroadcastReportUseCase;
import com.expressai.application.port.in.HideConversationUseCase;
import com.expressai.application.port.in.KnowledgeEntryUseCase;
import com.expressai.application.port.in.ListBotDocumentsUseCase;
import com.expressai.application.port.in.ListMessageTemplatesUseCase;
import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase;
import com.expressai.application.port.in.ManageApiKeysUseCase;
import com.expressai.application.port.in.ManageBotSurveyUseCase;
import com.expressai.application.port.in.ManageDailyManualOrdersUseCase;
import com.expressai.application.port.in.RecordCustomerPurchaseUseCase;
import com.expressai.application.port.in.ReplaceCustomerMemoryUseCase;
import com.expressai.application.port.in.ResetConversationContextUseCase;
import com.expressai.application.port.in.SendConversationMediaUseCase;
import com.expressai.application.port.in.SendConversationReplyUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase;
import com.expressai.application.port.in.UpdateConversationDisplayPhoneUseCase;
import com.expressai.application.port.in.UpdateConversationMarketingOptOutUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotKnowledgeEntryRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.OwnerAiGateway;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.AssistantProposalService;
import com.expressai.application.service.ClearBotConversationsService;
import com.expressai.application.service.DashboardChanges;
import com.expressai.application.service.DashboardReads;
import com.expressai.application.service.DashboardTools;
import com.expressai.application.service.InstagramLabQuotas;
import com.expressai.application.service.support.LinkTokens;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.service.support.ProposalDrafts;
import com.expressai.domain.enums.Plan;

import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.application.port.out.PendingAiTurnRepository;
import com.expressai.application.service.support.OwnerPhoneTeardown;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.OneShotReminderId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.assistant.AssistantProposalRepositoryAdapter;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.conversation.ConversationRepositoryAdapter;
import com.expressai.persistence.owneraction.OwnerActionLogRepositoryAdapter;
import com.expressai.persistence.ownertask.OwnerTaskRepositoryAdapter;
import com.expressai.persistence.pendingaiturn.PendingAiTurnRepositoryAdapter;
import com.expressai.persistence.reminder.OneShotReminderRepositoryAdapter;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({com.expressai.persistence.adminlink.BotAdminLinkCodeRepositoryAdapter.class,
    JdbcManagerLinks.class, BotRepositoryAdapter.class, ConversationRepositoryAdapter.class,
    OneShotReminderRepositoryAdapter.class, OwnerTaskRepositoryAdapter.class,
    OwnerActionLogRepositoryAdapter.class, AssistantProposalRepositoryAdapter.class,
    PendingAiTurnRepositoryAdapter.class})
class ManagerLinksIT extends AbstractPostgresIntegrationTest {
  @Autowired JdbcTemplate db;
  @Autowired ManagerLinks links;
  @Autowired BotRepository bots;
  @Autowired ConversationRepository conversations;
  @Autowired OneShotReminderRepository reminders;
  @Autowired OwnerTaskRepository tasks;
  @Autowired OwnerActionLogRepository ledger;
  @Autowired AssistantProposalRepository proposals;
  @Autowired PendingAiTurnRepository queue;
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private final UserId user = UserId.of("a");

  @BeforeEach void seed() {
    for (String id : new String[]{"a", "b"}) {
      db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES (?,?,now(),now())",
          id, id + "@example.test");
      db.update("INSERT INTO bots (id,user_id,name,personality,created_at,updated_at)"
          + " VALUES (?,?,'Bot','p',now(),now())", id, id);
    }
  }

  private void stage(UserId id, String token) {
    String hash = id.value().repeat(64);
    links.mint(id, hash, NOW.plusSeconds(600));
    assertThat(links.stage(hash, "34555", token, NOW, NOW, ignored -> {})).isTrue();
    assertThat(links.stage(hash, "34556", token, NOW, NOW, ignored -> {})).isFalse();
  }

  @Test void purgeForgetsOldLinksAndKeepsWhatHistoryCanStillReplay() {
    for (int months : new int[] {11, 13}) {
      db.update("INSERT INTO manager_link_intervals VALUES ('', ?, now() - interval '2 years',"
          + " now() - make_interval(months => ?))", "3460" + months, months);
      db.update("INSERT INTO manager_routes(phone_id, message_hash, completed, created_at)"
          + " VALUES ('', ?, true, now() - make_interval(months => ?))", "purge" + months, months);
    }
    ((JdbcManagerLinks) links).purge();
    assertThat(links.past("346011", null)).isTrue();
    assertThat(links.routed("purge11")).isTrue();
    assertThat(links.past("346013", null)).isFalse();
    assertThat(links.routed("purge13")).isFalse();
  }

  @Test void singleUseAndUniquePhone() {
    String token = "1".repeat(64);
    stage(user, token);
    assertThat(links.byPhone("34555")).isEmpty();
    assertThat(links.pending(token, NOW.plusSeconds(900))).isEmpty();
    stage(UserId.of("b"), "2".repeat(64));
    assertThat(links.confirm(token, NOW, (pending, old) -> {})).isTrue();
    assertThat(links.confirm(token, NOW, (pending, old) -> {})).isFalse();
    assertThat(links.confirm("2".repeat(64), NOW, (pending, old) -> {})).isFalse();
    assertThat(links.byPhone("34555").orElseThrow().userId()).isEqualTo(user);
  }

  @Test void targetedWritesSingleClaimOwnershipAndCascades() {
    String token = "1".repeat(64);
    stage(user, token);
    links.confirm(token, NOW, (pending, old) -> {});
    var link = links.byUser(user).orElseThrow();
    links.touch(link, NOW.plusSeconds(50));
    links.hold(link, "hello", NOW);
    assertThat(links.choose(link, BotId.of("b"), NOW)).isEmpty();
    assertThat(links.choose(link, BotId.of("a"), NOW).orElseThrow().text()).isEqualTo("hello");
    assertThat(links.choose(link, BotId.of("a"), NOW).orElseThrow().text()).isNull();
    links.touch(link, NOW.plusSeconds(10));
    assertThat(links.byUser(user).orElseThrow().active()).isEqualTo(BotId.of("a"));
    assertThat(links.byUser(user).orElseThrow().inbound()).isEqualTo(NOW.plusSeconds(50));
    db.update("DELETE FROM bots WHERE id='a'");
    assertThat(links.byUser(user).orElseThrow().active()).isNull();
    db.update("DELETE FROM users WHERE id='a'");
    assertThat(links.byUser(user)).isEmpty();
  }

  @Test void expiredCodesAndHeldQuestionsAreNeverConsumedAndStaleUnlinkIsIgnored() {
    String hash = "a".repeat(64);
    String token = "1".repeat(64);
    links.mint(user, hash, NOW);
    assertThat(links.stage(hash, "34555", token, NOW, NOW, ignored -> {})).isFalse();
    stage(user, token);
    links.confirm(token, NOW, (p, old) -> {});
    var link = links.byUser(user).orElseThrow();
    links.hold(link, "old", NOW);
    assertThat(links.choose(link, BotId.of("a"), NOW.plusSeconds(600))
        .orElseThrow().text()).isNull();
    var stale = new ManagerLinks.Link(user, "34666", NOW, NOW, null);
    assertThat(links.unlink(user, stale, ignored -> {})).isEmpty();
    assertThat(links.byPhone("34555")).isPresent();
    assertThat(links.unlink(user, link, ignored -> {})).isPresent();
    assertThat(links.unlink(user, null, ignored -> {})).isEmpty();
  }

  /** Separate committed transactions are essential here. A test transaction would hide the
   * seed rows from both connections and never exercise a contended update. */
  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void twoSessionsCanClaimEachSecretAndQuestionOnlyOnce() throws Exception {
    try {
      String hash = "3".repeat(64);
      String token = "4".repeat(64);
      links.mint(user, hash, NOW.plusSeconds(600));
      assertThatThrownBy(() -> links.stage(hash, "34555", token, NOW, NOW, ignored -> {
        assertThat(org.springframework.transaction.support.TransactionSynchronizationManager
            .isActualTransactionActive()).isFalse();
        throw new IllegalStateException("mail failed");
      })).isInstanceOf(IllegalStateException.class);
      assertThat(links.pending(token, NOW)).isEmpty();
      race(() -> links.stage(hash, "34555", token, NOW, NOW, ignored -> {}),
          () -> links.stage(hash, "34555", token, NOW, NOW, ignored -> {}));
      race(() -> links.confirm(token, NOW, (p, old) -> {}),
          () -> links.confirm(token, NOW, (p, old) -> {}));
      var link = links.byUser(user).orElseThrow();
      links.hold(link, "held", NOW);
      race(() -> links.choose(link, BotId.of("a"), NOW).orElseThrow().text() != null,
          () -> links.choose(link, BotId.of("a"), NOW).orElseThrow().text() != null);
      links.unlink(user, link, ignored -> {});
      stage(user, token);
      stage(UserId.of("b"), "5".repeat(64));
      race(() -> links.confirm(token, NOW, (p, old) -> {}),
          () -> links.confirm("5".repeat(64), NOW, (p, old) -> {}));
    } finally {
      clean();
    }
  }

  private void race(java.util.concurrent.Callable<Boolean> first,
      java.util.concurrent.Callable<Boolean> second) throws Exception {
    var start = new java.util.concurrent.CyclicBarrier(2);
    var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var one = pool.submit(() -> {
        start.await();
        return first.call();
      });
      var two = pool.submit(() -> {
        start.await();
        return second.call();
      });
      assertThat(one.get(15, java.util.concurrent.TimeUnit.SECONDS))
          .isNotEqualTo(two.get(15, java.util.concurrent.TimeUnit.SECONDS));
    } finally {
      pool.shutdownNow();
    }
  }

  @Test void privateRoutingSurvivesUnlinkAndDelayedHistory() {
    stage(user, "token");
    Instant start = db.queryForObject("SELECT clock_timestamp()", java.sql.Timestamp.class)
        .toInstant().minusSeconds(10);
    db.update("UPDATE account_manager_codes SET expires_at = clock_timestamp() + interval '1 hour' "
        + "WHERE user_id='a'");
    links.confirm("token", start, (p, old) -> {});
    var link = links.byUser(user).orElseThrow();
    links.remember("message", link);
    links.unlink(user, link, ignored -> {});
    assertThat(links.routed("message")).isTrue();
    assertThat(links.past("34555", start.plusSeconds(1))).isTrue();
    assertThat(links.past("34555", start.minusSeconds(1))).isFalse();
    assertThat(links.past("34666", NOW)).isFalse();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void failedChoiceRollsBackClaimQuestionAndEnqueue() {
    try {
      stage(user, "token");
      links.confirm("token", NOW, (p, old) -> {});
      var link = links.byUser(user).orElseThrow();
      links.hold(link, "secret", NOW);
      links.remember("choice", link);
      var conversation = ConversationId.of("choice-test");
      var bot = BotId.of("a");
      conversations.save(Conversation.startManager(conversation, bot,
          WhatsappJid.ofManager("34555"), NOW));
      var flushes = new java.util.concurrent.atomic.AtomicInteger();
      for (int step = 0; step < 3; step++) {
        int failure = step;
        assertThatThrownBy(() -> links.process("choice", link, () -> {
          if (failure == 0) throw new RuntimeException("injected " + failure);
        }, flushes::incrementAndGet, current -> {
          links.touch(current, NOW.plusSeconds(5));
          assertThat(links.choose(link, BotId.of("a"), NOW).orElseThrow().text()).isEqualTo("secret");
          if (failure == 1) throw new RuntimeException("injected " + failure);
          var thread = conversations.findById(conversation).orElseThrow();
          thread.appendUserMessage(MessageId.of("question"), "secret", NOW);
          conversations.save(thread);
          queue.enqueue(conversation, bot, NOW, Duration.ofSeconds(3), Duration.ofSeconds(12));
          throw new RuntimeException("injected " + failure);
        })).hasMessage("injected " + failure);
        assertThat(links.routed("choice")).isTrue();
        assertThat(links.byUser(user).orElseThrow()).isEqualTo(link);
        assertThat(conversations.findById(conversation).orElseThrow().messages()).isEmpty();
        assertThat(db.queryForObject("SELECT count(*) FROM pending_ai_turns WHERE conversation_id=?",
            Integer.class, conversation.value())).isZero();
      }
      var answers = new java.util.ArrayList<String>();
      for (int i = 0; i < 2; i++) {
        links.process("choice", link, () -> {}, flushes::incrementAndGet, current -> {
          String held = links.choose(link, bot, NOW).orElseThrow().text();
          answers.add(held);
          assertThat(links.complete("choice", current)).isTrue();
          var thread = conversations.findById(conversation).orElseThrow();
          thread.appendUserMessage(MessageId.of("question"), held, NOW);
          conversations.save(thread);
          queue.enqueue(conversation, bot, NOW, Duration.ofSeconds(3), Duration.ofSeconds(12));
        });
      }
      assertThat(flushes.get()).isOne();
      assertThat(answers).containsExactly("secret");
      assertThat(conversations.findById(conversation).orElseThrow().messages()).hasSize(1);
      assertThat(db.queryForObject("SELECT revision FROM pending_ai_turns WHERE conversation_id=?",
          Long.class, conversation.value())).isOne();
    } finally {
      db.update("DELETE FROM manager_routes WHERE message_hash='choice'");
      clean();
    }
  }

  @Test void holdsMergeUntilExpiryAndRespectSelection() {
    stage(user, "token");
    links.confirm("token", NOW, (p, old) -> {});
    var link = links.byUser(user).orElseThrow();
    links.hold(link, "first", NOW);
    links.hold(link, "second", NOW.plusSeconds(1));
    assertThat(links.choose(link, BotId.of("a"), NOW.plusSeconds(2)).orElseThrow().text())
        .isEqualTo("first\nsecond");
    assertThat(links.hold(link, "late", NOW.plusSeconds(3))).isFalse();
    var selected = links.byUser(user).orElseThrow();
    links.hold(selected, "expired", NOW);
    links.hold(selected, "x".repeat(4095), NOW.plusSeconds(601));
    assertThat(links.hold(selected, "tail", NOW.plusSeconds(602))).isFalse();
    assertThat(links.choose(selected, BotId.of("a"), NOW.plusSeconds(603)).orElseThrow().text())
        .isEqualTo("x".repeat(4095));
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void confirmationCommitsEveryLegacyTeardownAndLedgerEntry() {
    try {
      db.update("UPDATE bots SET user_id='a', admin_phone='34555', admin_phone_verified_at=now() "
          + "WHERE id IN ('a','b')");
      for (var bot : bots.findByOwner(user)) {
        var id = ConversationId.of("legacy-" + bot.id().value());
        var thread = Conversation.start(id, bot.id(), WhatsappJid.of("34555@s.whatsapp.net"), NOW);
        thread.markOwnerAdmin();
        thread.rememberFact("old", "owner", NOW);
        conversations.save(thread);
        reminders.save(OneShotReminder.create(OneShotReminderId.of("r-" + id.value()),
            id, NOW.plusSeconds(5), "note", null, NOW));
        for (int i = 0; i < 2; i++) {
          proposals.insert(AssistantProposal.pending("p-" + id.value() + i, bot.id(), id,
              AssistantProposal.Kind.SEND_EMAIL, java.util.Map.of(), "summary", NOW));
        }
      }
      var decisions = new ProposalDecisions(proposals, ledger, () -> java.util.UUID.randomUUID().toString());
      var teardown = new OwnerPhoneTeardown(conversations, reminders, decisions, tasks);
      stage(user, "migrate");
      assertThat(links.confirm("migrate", NOW, (pending, old) -> {
        for (var bot : bots.findByOwner(user)) {
          teardown.run(bot, NOW);
          bots.clearAdminPhone(bot);
        }
      })).isTrue();
      assertThat(bots.findByOwner(user)).hasSize(2).allSatisfy(bot -> {
        var id = ConversationId.of("legacy-" + bot.id().value());
        assertThat(bot.adminPhone()).isEmpty();
        var thread = conversations.findById(id).orElseThrow();
        assertThat(thread.contextCheckpointAt()).contains(NOW);
        assertThat(thread.customerMemory()).isEmpty();
        assertThat(reminders.findDue(NOW.plusSeconds(6))).noneMatch(r -> id.equals(r.conversationId()));
        assertThat(proposals.findPendingByThread(id)).isEmpty();
        assertThat(ledger.recentByConversation(id, 10)).hasSize(2);
      });
    } finally {
      clean();
    }
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void confirmationOwnsBotBeforeDeletionCanCascade() throws Exception {
    var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
    var entered = new CountDownLatch(1);
    var resume = new CountDownLatch(1);
    try {
      var thread = Conversation.start(ConversationId.of("delete-race"), BotId.of("a"),
          WhatsappJid.of("34555@s.whatsapp.net"), NOW);
      thread.markOwnerAdmin();
      conversations.save(thread);
      db.update("UPDATE bots SET admin_phone='34555', admin_phone_verified_at=now() WHERE id='a'");
      stage(user, "delete");
      var confirm = pool.submit(() -> links.confirm("delete", NOW, (pending, old) -> {
        entered.countDown();
        try {
          assertThat(resume.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
          throw new AssertionError(interrupted);
        }
        conversations.checkpointAndMarkRead(thread.id(), NOW);
        bots.clearAdminPhone(bots.findById(thread.botId()).orElseThrow());
      }));
      assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
      // This separate connection must already see the parent lock before the checkpoint.
      assertThatThrownBy(() -> db.queryForObject(
          "SELECT id FROM bots WHERE id='a' FOR UPDATE NOWAIT", String.class))
          .isInstanceOf(org.springframework.dao.DataAccessException.class)
          .hasRootCauseInstanceOf(java.sql.SQLException.class);
      var deletion = pool.submit(() -> db.update("DELETE FROM bots WHERE id='a'"));
      resume.countDown();
      assertThat(confirm.get(10, TimeUnit.SECONDS)).isTrue();
      assertThat(deletion.get(10, TimeUnit.SECONDS)).isOne();
      assertThat(conversations.findById(thread.id())).isEmpty();
    } finally {
      resume.countDown();
      pool.shutdownNow();
      pool.awaitTermination(10, TimeUnit.SECONDS);
      clean();
    }
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void bulkClearLocksTheApprovedCustomersAndKeepsOwnerThreads() throws Exception {
    var bot = BotId.of("a");
    var id = ConversationId.of("target");
    var thread = Conversation.startManager(ConversationId.of("manager"), bot,
        WhatsappJid.ofManager("34555"), NOW);
    var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
    try {
      conversations.save(thread);
      conversations.save(Conversation.start(id, bot, WhatsappJid.of("34111@s.whatsapp.net"), NOW));
      conversations.save(Conversation.start(ConversationId.of("outside"), BotId.of("b"),
          WhatsappJid.of("34111@s.whatsapp.net"), NOW));
      var clear = new ClearBotConversationsService(bots, conversations);
      var command = new ClearBotConversationsUseCase.Command(user, bot);
      var original = links.withBotLock(bot, () -> conversations.lockCustomerVersions(bot));
      assertThat(original).hasSize(1);
      db.update("UPDATE conversations SET display_phone='new' WHERE id='target'");
      assertThatThrownBy(() -> links.withBotLock(bot, () -> {
        clear.clearCustomers(command, original);
        return true;
      })).isInstanceOf(IllegalStateException.class);
      assertThat(conversations.findById(id)).isPresent();

      var waiting = links.withBotLock(bot, () -> {
        var current = conversations.lockCustomerVersions(bot);
        var started = new CountDownLatch(1);
        var update = pool.submit(() -> {
          started.countDown();
          return db.update("UPDATE conversations SET display_phone='race' WHERE id='target'");
        });
        try {
          assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
          assertThatThrownBy(() -> update.get(150, TimeUnit.MILLISECONDS))
              .isInstanceOf(java.util.concurrent.TimeoutException.class);
        } catch (InterruptedException interrupted) {
          throw new AssertionError(interrupted);
        }
        clear.clearCustomers(command, current);
        return update;
      });
      assertThat(waiting.get(5, TimeUnit.SECONDS)).isZero();
      assertThat(conversations.findById(id)).isEmpty();
      assertThat(conversations.findById(thread.id())).isPresent();
      assertThat(conversations.findById(ConversationId.of("outside"))).isPresent();
    } finally {
      pool.shutdownNow();
      clean();
    }
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void simultaneousOwnersAndCompetingApprovalsUseTheOriginalThreadOnce() throws Exception {
    var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var manager = new JdbcManagerLinks(db, transactions, "shared", "34999");
      var ids = (IdGenerator) () -> java.util.UUID.randomUUID().toString();
      var lines = new OwnerLines(manager, new ManagerNumber("shared", "34999", ""),
          bots, conversations, () -> NOW, ids);
      var replies = mock(SendConversationReplyUseCase.class);
      var reads = new DashboardReads(mock(BotContactsUseCase.class), mock(GetBroadcastReportUseCase.class),
          mock(ListMessageTemplatesUseCase.class), mock(ManageAnnouncementSchedulesUseCase.class),
          mock(BotAssetRepository.class), mock(CatalogProductsUseCase.class),
          mock(GetBatchPreorderStatusUseCase.class), mock(ManageDailyManualOrdersUseCase.class),
          mock(ManageBotSurveyUseCase.class), mock(ListBotDocumentsUseCase.class),
          mock(KnowledgeEntryUseCase.class), mock(InstagramPostRepository.class),
          new InstagramLabQuotas(1, 2, 3, 4), mock(UserRepository.class),
          mock(GetAccountBillingUseCase.class), conversations, () -> NOW);
      var changes = new DashboardChanges(reads, mock(BotContactRepository.class), reads.contacts(),
          conversations, mock(FetchConversationMediaUseCase.class), mock(SendConversationMediaUseCase.class),
          replies, mock(UpdateConversationDisplayPhoneUseCase.class),
          mock(UpdateConversationMarketingOptOutUseCase.class), mock(RecordCustomerPurchaseUseCase.class),
          mock(ResetConversationContextUseCase.class), mock(ReplaceCustomerMemoryUseCase.class),
          mock(DismissSupervisionUseCase.class), mock(HideConversationUseCase.class),
          new ClearBotConversationsService(bots, conversations), mock(ManageApiKeysUseCase.class));
      var tools = new DashboardTools(bots, conversations, lines,
          PlanResolver.of(mock(SubscriptionRepository.class), Plan.FREE), reads, changes,
          mock(com.expressai.application.service.DashboardOperations.class),
          new ProposalDrafts(proposals, ids), () -> NOW, "https://app.test");
      var service = new AssistantProposalService(bots, proposals,
          mock(BotKnowledgeEntryRepository.class), mock(ExecuteOwnerActionUseCase.class),
          mock(ConfigureAutomationUseCase.class), new ProposalDecisions(proposals, ledger, ids),
          conversations, mock(OwnerThreadMessenger.class), ids, () -> NOW.plusSeconds(5),
          mock(UpdateBotSettingsUseCase.class), lines, tools);
      var start = new java.util.concurrent.CyclicBarrier(2);
      var owners = new java.util.ArrayList<java.util.concurrent.Future<AssistantProposal>>();
      for (String id : java.util.List.of("a", "b")) {
        db.update("UPDATE bots SET whatsapp_phone_number_id=? WHERE id=?", "pn-" + id, id);
        var bot = bots.findById(BotId.of(id)).orElseThrow();
        String phone = id.equals("a") ? "34555" : "34666";
        manager.mint(bot.ownerId(), id, NOW.plusSeconds(600));
        assertThat(manager.stage(id, phone, "t" + id, NOW, NOW, ignored -> {})).isTrue();
        assertThat(manager.confirm("t" + id, NOW, (p, previous) -> {})).isTrue();
        var thread = lines.open(bot, manager.byUser(bot.ownerId()).orElseThrow()).orElseThrow();
        var customer = Conversation.start(ConversationId.of("target-" + id), bot.id(),
            WhatsappJid.of("34333@s.whatsapp.net"), NOW);
        conversations.save(customer);
        var request = new OwnerAiGateway.ToolCall("dashboard_change", java.util.Map.of(
            "action", "reply", "args", java.util.Map.of("conversation_id", customer.id().value(),
                "text", "reply-" + id)));
        owners.add(pool.submit(() -> {
          start.await(5, TimeUnit.SECONDS);
          var staged = new java.util.ArrayList<AssistantProposal>();
          assertThat(tools.dispatch(bot, thread, request, () -> true, staged::add)).startsWith("PROPOSED");
          return proposals.findById(staged.getFirst().id()).orElseThrow();
        }));
      }
      org.mockito.Mockito.when(replies.send(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> {
        assertThat(org.springframework.transaction.support.TransactionSynchronizationManager
            .isActualTransactionActive()).isFalse();
        return null;
      });
      for (var owner : owners) {
        var draft = owner.get(10, TimeUnit.SECONDS);
        String id = draft.botId().value();
        var sender = conversations.findById(draft.ownerConversationId()).orElseThrow().jid();
        var wrong = WhatsappJid.ofManager(id.equals("a") ? "34666" : "34555");
        assertThat(service.admitWhatsapp(draft.botId(), wrong, draft.id(), true, NOW)).isNull();
        java.util.concurrent.Callable<Boolean> approve = () -> {
          var run = service.admitWhatsapp(draft.botId(), sender, draft.id(), true, NOW);
          if (run == null) return false;
          // A losing double tap returns only an already-decided notice.
          run.run();
          return true;
        };
        var first = pool.submit(approve);
        var second = pool.submit(approve);
        assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
        assertThat(second.get(10, TimeUnit.SECONDS)).isTrue();
        assertThat(proposals.findById(draft.id()).orElseThrow().status())
            .isEqualTo(AssistantProposal.Status.EXECUTED);
        org.mockito.Mockito.verify(replies).send(new SendConversationReplyUseCase.Command(
            UserId.of(id), ConversationId.of("target-" + id), "reply-" + id, draft.botId()));
        assertThat(ledger.recentByConversation(draft.ownerConversationId(), 5)).hasSize(1);
      }
      org.mockito.Mockito.verifyNoMoreInteractions(replies);
    } finally {
      pool.shutdownNow();
      clean();
    }
  }

  private void clean() {
    db.update("DELETE FROM bots WHERE id IN ('a','b')");
    db.update("DELETE FROM users WHERE id IN ('a','b')");
    db.update("DELETE FROM manager_link_intervals");
  }

  @Test void delayedCodeDoesNotExtendInitialWindow() {
    var at = NOW.minusSeconds(500);
    links.mint(user, "code", NOW.plusSeconds(60));
    assertThat(links.stage("code", "34555", "token", NOW, at, ignored -> {})).isTrue();
    assertThat(links.confirm("token", NOW, (p, old) -> {})).isTrue();
    assertThat(links.byUser(user).orElseThrow().inbound()).isEqualTo(at);
  }

  @Autowired org.springframework.transaction.PlatformTransactionManager transactions;

  private ManagerLinks.Link linked() {
    stage(user, "confirmed");
    assertThat(links.confirm("confirmed", NOW, (p, old) -> {})).isTrue();
    return links.byUser(user).orElseThrow();
  }

  @Test void disabledAndRotatedNumbersProtectOnlyTheirOwnHistory() {
    var old = new JdbcManagerLinks(db, transactions, "old", "34999");
    old.registerNumber();
    Instant at = Instant.now().minusSeconds(10);
    old.mint(user, "hash", at.plusSeconds(600));
    old.stage("hash", "34555", "token", at, at, ignored -> {});
    old.confirm("token", at, (p, previous) -> {});
    old.remember("private", old.byUser(user).orElseThrow());
    var rotated = new JdbcManagerLinks(db, transactions, "other", "34888");
    assertThat(rotated.byPhone("34555")).isEmpty();
    assertThat(rotated.protectedEvent("old", "34555", null, at)).isTrue();
    old.unlink(user, null, ignored -> {});
    for (var current : java.util.List.of(links, rotated)) {
      assertThat(current.protectedEvent("old", "34555", "private", at.plusSeconds(60))).isTrue();
      assertThat(current.protectedEvent("old", "34555", null, at.plusSeconds(2))).isTrue();
      assertThat(current.protectedEvent("other", "34555", "private", at)).isFalse();
      assertThat(current.protectedEvent("other", "34999", "copy", at)).isTrue();
    }
  }

  @Test void sameNumberWithNewMetaIdKeepsLinksAndProtection() {
    var old = new JdbcManagerLinks(db, transactions, "old", "34999");
    old.registerNumber();
    Instant at = Instant.now().minusSeconds(10);
    for (String id : new String[] {"a", "b"}) {
      UserId owner = UserId.of(id);
      old.mint(owner, "hash" + id, at.plusSeconds(600));
      old.stage("hash" + id, "3455" + id.hashCode(), "token" + id, at, at, ignored -> {});
      old.confirm("token" + id, at, (p, previous) -> {});
    }
    UserId former = UserId.of("b");
    String current = "3455" + "a".hashCode();
    String past = "3455" + "b".hashCode();
    old.remember("private", old.byUser(user).orElseThrow());
    old.observe("both", null);
    old.unlink(former, null, ignored -> {});
    old.mint(former, "waiting", at.plusSeconds(600));

    var renewed = new JdbcManagerLinks(db, transactions, "new", "34999");
    renewed.observe("both", null);
    renewed.registerNumber();
    renewed.registerNumber();

    assertThat(renewed.byPhone(current)).hasValueSatisfying(l -> assertThat(l.userId()).isEqualTo(user));
    assertThat(renewed.byUser(former)).isEmpty();
    assertThat(renewed.active("waiting", at)).isTrue();
    assertThat(renewed.routed("private")).isTrue();
    assertThat(renewed.protectedEvent("new", current, null, at.plusSeconds(60))).isTrue();
    assertThat(renewed.protectedEvent("new", past, null, at.plusSeconds(2))).isTrue();
    assertThat(renewed.protectedEvent("new", "34777", null, at.plusSeconds(2))).isFalse();
  }

  @Test void historyFirstStillAdmitsExactlyOneLiveDelivery() {
    var link = linked();
    links.observe("first", link);
    assertThat(links.routed("first")).isTrue();
    var runs = new java.util.concurrent.atomic.AtomicInteger();
    for (int i = 0; i < 2; i++) {
      links.remember("first", link);
      links.process("first", link, () -> {}, () -> {}, current -> {
        runs.incrementAndGet();
        assertThat(links.complete("first", current)).isTrue();
      });
    }
    assertThat(runs.get()).isOne();
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void restartBeforeEffectAllowsOneWinnerAfterwards() throws Exception {
    try {
      var link = linked();
      links.remember("restart", link);
      links.process("restart", link, () -> {}, () -> {}, l -> links.defer("restart", "picker"));
      var restarted = new JdbcManagerLinks(db, transactions, "", "");
      restarted.remember("restart", link);
      var resumed = new java.util.concurrent.atomic.AtomicBoolean();
      restarted.process("restart", link, () -> {}, () -> {}, l -> {
        assertThat(restarted.deferred("restart")).contains("picker");
        resumed.set(true);
      });
      assertThat(resumed.get()).isTrue();
      race(() -> links.complete("restart", link), () -> restarted.complete("restart", link));
      restarted.process("restart", link, () -> {}, () -> {}, l -> {
        throw new AssertionError("already started");
      });
    } finally {
      db.update("DELETE FROM manager_routes WHERE message_hash='restart'");
      clean();
    }
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void failedQuestionKeepsItsFirstAssistantAfterAnotherSelection() {
    try {
      db.update("UPDATE bots SET user_id='a' WHERE id='b'");
      var link = linked();
      links.choose(link, BotId.of("a"), NOW);
      links.remember("pin", link);
      assertThatThrownBy(() -> links.process("pin", link, () -> {}, () -> {}, l -> {
        throw new IllegalStateException("enqueue");
      })).hasMessage("enqueue");
      links.choose(link, BotId.of("b"), NOW);
      var later = links.byUser(user).orElseThrow();
      links.remember("pin", later);
      var selected = new java.util.ArrayList<BotId>();
      links.process("pin", later, () -> {}, () -> {}, l -> selected.add(l.active()));
      assertThat(selected).containsExactly(BotId.of("a"));
      assertThat(links.retried("pin")).isTrue();
    } finally {
      db.update("DELETE FROM manager_routes WHERE message_hash='pin'");
      clean();
    }
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void flushRunsOnlyAfterCommitAndResumesAfterInterruption() {
    try {
      var link = linked();
      links.remember("flush", link);
      var count = new java.util.concurrent.atomic.AtomicInteger();
      Runnable flush = () -> {
        assertThat(org.springframework.transaction.support.TransactionSynchronizationManager
            .isActualTransactionActive()).isFalse();
        count.incrementAndGet();
      };
      assertThatThrownBy(() -> links.process("flush", link, () -> {
        throw new IllegalStateException("rollback");
      }, flush, l -> {})).hasMessage("rollback");
      assertThat(count.get()).isZero();
      assertThatThrownBy(() -> links.process("flush", link, () -> {}, () -> {
        throw new IllegalStateException("restart");
      }, l -> {})).hasMessage("restart");
      for (int i = 0; i < 2; i++) links.process("flush", link, () -> {}, flush, l -> {});
      assertThat(count.get()).isOne();
    } finally {
      db.update("DELETE FROM manager_routes WHERE message_hash='flush'");
      clean();
    }
  }

  @Test void heldLimitKeepsOriginalAndFirstDeadline() {
    var link = linked();
    String first = "x".repeat(4094);
    assertThat(links.hold(link, first, NOW)).isTrue();
    assertThat(links.hold(link, "y", NOW.plusSeconds(500))).isTrue();
    assertThat(links.hold(link, "z", NOW.plusSeconds(501))).isFalse();
    assertThat(db.queryForObject("SELECT held_text FROM account_manager_links WHERE user_id='a'",
        String.class)).isEqualTo(first + "\ny");
    assertThat(links.choose(link, BotId.of("a"), NOW.plusSeconds(600)).orElseThrow().text()).isNull();
  }

  @Test void learnedWabaSurvivesRestartWithoutTemplateConfiguration() {
    var active = new JdbcManagerLinks(db, transactions, "shared", "34999");
    active.registerNumber();
    active.retainWaba("wa");
    var restarted = new JdbcManagerLinks(db, transactions, "shared", "34999");
    restarted.registerNumber();
    assertThat(restarted.managerWaba()).contains("wa");
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void taskInsertJoinsLockAndSubmissionRequiresCommit() {
    try {
      var bot = BotId.of("a");
      var id = ConversationId.of("queue-task");
      conversations.save(Conversation.startManager(id, bot, WhatsappJid.ofManager("34555"), NOW));
      var task = com.expressai.domain.entity.OwnerTask.queue(
          com.expressai.domain.id.OwnerTaskId.of("task"), bot, id, "goal", NOW);
      var submitted = new java.util.concurrent.atomic.AtomicBoolean();
      assertThatThrownBy(() -> links.withBotLock(bot, () -> {
        tasks.save(task);
        tasks.afterCommit(() -> submitted.set(true));
        throw new IllegalStateException("rollback");
      })).hasMessage("rollback");
      assertThat(tasks.findById(task.id())).isEmpty();
      assertThat(submitted.get()).isFalse();
      links.withBotLock(bot, () -> {
        tasks.save(task);
        tasks.afterCommit(() -> submitted.set(true));
        assertThat(submitted.get()).isFalse();
        return true;
      });
      assertThat(submitted.get()).isTrue();
    } finally {
      clean();
    }
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void employeeAdmissionWaitsForRevocationOfSameDigits() throws Exception {
    var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
    try {
      var bot = BotId.of("a");
      db.update("UPDATE bots SET admin_phone='34555', whatsapp_phone_number_id='pn', "
          + "admin_phone_verified_at=? WHERE id='a'", java.sql.Timestamp.from(NOW));
      assertThat(links.admitEmployee(bot, "pn", "34555", NOW)).isTrue();
      var started = new CountDownLatch(1);
      var waiting = links.withBotLock(bot, () -> {
        db.update("UPDATE bots SET admin_phone_verified_at=? WHERE id='a'",
            java.sql.Timestamp.from(NOW.plusSeconds(1)));
        var attempt = pool.submit(() -> {
          started.countDown();
          return links.admitEmployee(bot, "pn", "34555", NOW);
        });
        try {
          assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
          assertThatThrownBy(() -> attempt.get(150, TimeUnit.MILLISECONDS))
              .isInstanceOf(java.util.concurrent.TimeoutException.class);
        } catch (InterruptedException interrupted) {
          throw new AssertionError(interrupted);
        }
        return attempt;
      });
      assertThat(waiting.get(5, TimeUnit.SECONDS)).isFalse();
    } finally {
      pool.shutdownNow();
      clean();
    }
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void approvalWaitingBehindRelinkSeesNewVerification() throws Exception {
    var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
    try {
      var bot = BotId.of("a");
      var jid = WhatsappJid.of("34555@s.whatsapp.net");
      var thread = Conversation.start(ConversationId.of("admit"), bot, jid, NOW);
      thread.markOwnerAdmin();
      conversations.save(thread);
      db.update("UPDATE bots SET admin_phone='34555', admin_phone_verified_at=? WHERE id='a'",
          java.sql.Timestamp.from(NOW));
      proposals.insert(AssistantProposal.pending("approval", bot, thread.id(),
          AssistantProposal.Kind.SEND_EMAIL, java.util.Map.of(), "summary", NOW));
      var actions = mock(ExecuteOwnerActionUseCase.class);
      var lines = new OwnerLines(links, new ManagerNumber("", "", ""), bots, conversations,
          () -> NOW, () -> "id");
      var service = new AssistantProposalService(bots, proposals,
          mock(BotKnowledgeEntryRepository.class), actions, mock(ConfigureAutomationUseCase.class),
          new ProposalDecisions(proposals, ledger, () -> "ledger"), conversations,
          mock(OwnerThreadMessenger.class), () -> "id", () -> NOW.plusSeconds(3),
          mock(UpdateBotSettingsUseCase.class), lines,
          mock(DashboardTools.class));
      var waiting = links.withBotLock(bot, () -> {
        db.update("UPDATE bots SET admin_phone_verified_at=? WHERE id='a'",
            java.sql.Timestamp.from(NOW.plusSeconds(1)));
        var attempt = pool.submit(() -> service.settleWhatsapp(bot, jid, "approval", true, NOW));
        assertThatThrownBy(() -> attempt.get(250, TimeUnit.MILLISECONDS))
            .isInstanceOf(java.util.concurrent.TimeoutException.class);
        return attempt;
      });
      assertThat(waiting.get(5, TimeUnit.SECONDS)).isFalse();
      assertThat(proposals.findById("approval").orElseThrow().status())
          .isEqualTo(AssistantProposal.Status.PENDING);
      org.mockito.Mockito.verifyNoInteractions(actions);
    } finally {
      pool.shutdownNow();
      clean();
    }
  }

  @Autowired com.expressai.application.port.out.BotAdminLinkCodeRepository legacy;

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void replacedTokenCannotBindWhileConfirmationWaitsForBot() throws Exception {
    var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
    var bot = BotId.of("a");
    try {
      legacy.put(bot, "123456", NOW.plusSeconds(600));
      legacy.putPending(bot, "34555", "old", NOW.plusSeconds(600));
      var read = new CountDownLatch(1);
      var waiting = links.withBotLock(bot, () -> {
        var attempt = pool.submit(() -> {
          var captured = legacy.findPendingByTokenHash("old", NOW).orElseThrow();
          read.countDown();
          return links.withBotLock(bot, () -> legacy.consumePending(captured, "old", NOW));
        });
        try {
          assertThat(read.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
          throw new AssertionError(interrupted);
        }
        legacy.put(bot, "654321", NOW.plusSeconds(600));
        return attempt;
      });
      assertThat(waiting.get(5, TimeUnit.SECONDS)).isFalse();
      assertThat(legacy.isActiveCode(bot, "654321", NOW)).isTrue();
    } finally {
      pool.shutdownNow();
      clean();
    }
  }

  @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void acceptedIdAndProgressRollBackTogetherWithoutReopeningDelivery() {
    var manager = new JdbcManagerLinks(db, transactions, "reports", "34999");
    String hash = LinkTokens.sha256Hex("accepted");
    try {
      manager.mint(user, "code", NOW.plusSeconds(600));
      manager.stage("code", "34555", "token", NOW, NOW, ignored -> {});
      manager.confirm("token", NOW, (p, previous) -> {});
      var number = new ManagerNumber("reports", "34999", "");
      var lines = new OwnerLines(manager, number, bots, conversations, () -> NOW, () -> "report");
      var bot = bots.findById(BotId.of("a")).orElseThrow();
      var thread = lines.open(bot, manager.byUser(user).orElseThrow()).orElseThrow();
      var task = com.expressai.domain.entity.OwnerTask.queue(
          com.expressai.domain.id.OwnerTaskId.of("chunk"), bot.id(), thread.id(), "goal", NOW);
      task.start(NOW);
      task.complete("report", NOW);
      tasks.save(task);
      assertThat(tasks.claimForDelivery(task.id(), NOW)).isTrue();
      var whatsapp = mock(WhatsappGateway.class);
      org.mockito.Mockito.when(whatsapp.sendText("reports", WhatsappJid.of("34555@s.whatsapp.net"),
          "report")).thenReturn("accepted");
      var delivery = new OwnerThreadDelivery(conversations, whatsapp, null, () -> "id", lines, number);
      assertThatThrownBy(() -> delivery.sendChunks(bot, thread, "report", 0, offset -> {
        tasks.advanceReport(task.id(), offset);
        assertThat(manager.routed(hash)).isTrue();
        throw new IllegalStateException("rollback");
      })).isInstanceOf(OwnerThreadDelivery.AcceptedChunkFailure.class);
      assertThat(manager.routed(hash)).isFalse();
      assertThat(tasks.reportOffset(task.id())).isZero();
      assertThat(tasks.claimForDelivery(task.id(), NOW.plusSeconds(1))).isFalse();
    } finally {
      db.update("DELETE FROM manager_routes WHERE phone_id='reports' AND message_hash=?", hash);
      clean();
    }
  }
}
