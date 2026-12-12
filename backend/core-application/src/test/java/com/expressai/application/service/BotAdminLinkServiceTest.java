package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.BotAdminLinkUseCase.LinkStatus;
import com.expressai.application.port.in.BotAdminLinkUseCase.MintedCode;
import com.expressai.application.port.in.ExecuteOwnerActionUseCase;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.application.port.out.PendingOwnerActionRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.service.support.AdminLinkAlerts;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.entity.OwnerTask;
import com.expressai.domain.entity.PendingOwnerAction;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.OwnerTaskId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BotAdminLinkServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-31T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final UserId STRANGER = UserId.of("u-2");
  private static final BotId BOT_ID = BotId.of("bot-1");

  @Mock private BotAdminLinkCodeRepository codes;
  @Mock private BotRepository bots;
  @Mock private IntegrationRepository integrations;
  @Mock private ConversationRepository conversations;
  @Mock private PendingOwnerActionRepository pendingOwnerActions;
  @Mock private ExecuteOwnerActionUseCase ownerActions;
  @Mock private OneShotReminderRepository oneShotReminders;
  @Mock private OwnerTaskRepository ownerTasks;
  @Mock private Clock clock;
  @Mock private UserRepository users;
  @Mock private AccountSecurityNotifier notifier;

  private BotAdminLinkService service;

  @BeforeEach
  void setUp() {
    lenient().when(users.findById(OWNER))
        .thenReturn(Optional.of(User.newSignup(OWNER, Email.of("login@example.com"), NOW)));
    service = new BotAdminLinkService(
        codes, bots, integrations, conversations, pendingOwnerActions, ownerActions,
        oneShotReminders, clock, ownerTasks,
        new AdminLinkAlerts(users, notifier, "https://app.example.test"));
  }

  private Conversation adminThread() {
    Conversation thread = Conversation.start(
        ConversationId.of("c-owner"), BOT_ID,
        WhatsappJid.of("34670111222@s.whatsapp.net"), NOW.minusSeconds(3600));
    thread.markOwnerAdmin();
    thread.appendUserMessage(
        com.expressai.domain.id.MessageId.of("m-1"), "hola", NOW.minusSeconds(1800));
    return thread;
  }

  private Bot bot() {
    return Bot.create(BOT_ID, OWNER, "Helper", "Friendly", NOW.minusSeconds(86400));
  }

  @Test
  void mintStoresASixDigitCodeForTheBotWithTenMinuteTtl() {
    when(clock.now()).thenReturn(NOW);
    Bot linked = bot();
    linked.linkAdminPhone("34670111222", NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(linked));

    MintedCode minted = service.mint(OWNER, BOT_ID);

    assertThat(minted.code()).hasSize(6).containsOnlyDigits();
    assertThat(minted.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
    verify(codes).put(BOT_ID, minted.code(), minted.expiresAt());
  }

  @Test
  void mintByANonOwnerIsRejected() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    assertThatThrownBy(() -> service.mint(STRANGER, BOT_ID))
        .isInstanceOf(BotOwnershipException.class);
    verify(codes, never()).put(any(), any(), any());
  }

  @Test
  void statusReportsLinkAndEmailPrerequisites() {
    Bot bot = bot();
    bot.linkAdminPhone("34670111222", NOW.minusSeconds(600));
    bot.setNotificationEmail(Email.of("inbox@example.com"), NOW.minusSeconds(600));
    Integration smtp = Integration.placeholder(
        IntegrationId.of("int-1"), BOT_ID, IntegrationType.SMTP);
    smtp.connectSmtp(new Integration.SmtpCredentials(
        "smtp.example.com", 587, "user@example.com", "secret",
        Email.of("from@example.com"), Integration.SmtpSecurity.STARTTLS));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(integrations.findByBotId(BOT_ID)).thenReturn(List.of(smtp));

    LinkStatus status = service.status(OWNER, BOT_ID);

    assertThat(status.linked()).isTrue();
    assertThat(status.maskedPhone()).endsWith("222");
    assertThat(status.maskedPhone()).doesNotContain("34670111");
    assertThat(status.verifiedAt()).isEqualTo(NOW.minusSeconds(600));
    assertThat(status.emailTransportConnected()).isTrue();
    assertThat(status.notificationEmailSet()).isTrue();
  }

  @Test
  void statusReportsMissingPrerequisitesOnABareBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(integrations.findByBotId(BOT_ID)).thenReturn(List.of());

    LinkStatus status = service.status(OWNER, BOT_ID);

    assertThat(status.linked()).isFalse();
    assertThat(status.maskedPhone()).isNull();
    assertThat(status.emailTransportConnected()).isFalse();
    assertThat(status.notificationEmailSet()).isFalse();
  }

  @Test
  void unlinkClearsThePhoneAndTheHandshakeRow() {
    Bot bot = bot();
    bot.linkAdminPhone("34670111222", NOW.minusSeconds(600));
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    service.unlink(OWNER, BOT_ID);

    assertThat(bot.hasVerifiedAdminPhone()).isFalse();
    verify(bots).save(bot);
    verify(codes).delete(BOT_ID);
    verify(notifier).send(eq("login@example.com"), contains("desvinculado"), contains("•222"));
  }

  @Test
  void unlinkingABotThatWasNeverLinkedSendsNoAlert() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    service.unlink(OWNER, BOT_ID);

    verify(notifier, never()).send(anyString(), anyString(), anyString());
  }

  // ── Unlink tears the admin context down; kind stays sticky (spec 2026-09-05 v2) ─────────

  /** Arrange: the owner's bot with a linked phone and the given OWNER_ADMIN threads on it. */
  private Bot linkedBotWithOwnerThreads(Conversation... threads) {
    Bot bot = bot();
    bot.linkAdminPhone("34670111222", NOW.minusSeconds(600));
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(conversations.findAllByBotIdAndKind(BOT_ID, ConversationKind.OWNER_ADMIN))
        .thenReturn(List.of(threads));
    return bot;
  }

  /** The regression guard against v1 (PR #120): kind is read by metrics, collection sends, the
   *  reminder sender, the alert deliverers and read_conversation, so it must NOT flip — and no
   *  full-row save either, which would clobber an in-flight owner turn's own write. Unlink
   *  checkpoints every owner thread through a targeted column update (the customer persona the
   *  router now sends this phone to never replays the admin transcript) and marks it read (an
   *  owner thread is never pending owner attention); the pause stays, so the thread shows in
   *  the list with "Reanudar bot" one click away. */
  @Test
  void unlinkCheckpointsEveryOwnerThreadWithoutSavingOrReclassifyingIt() {
    Conversation current = adminThread();
    current.pauseBot(NOW.minusSeconds(300));
    Conversation stale = Conversation.start(
        ConversationId.of("c-owner-old"), BOT_ID,
        WhatsappJid.of("34670999888@s.whatsapp.net"), NOW.minusSeconds(86400));
    stale.markOwnerAdmin();
    Bot bot = linkedBotWithOwnerThreads(current, stale);

    service.unlink(OWNER, BOT_ID);

    assertThat(bot.hasVerifiedAdminPhone()).isFalse();
    verify(bots).save(bot);
    verify(codes).delete(BOT_ID);
    for (Conversation thread : List.of(current, stale)) {
      verify(conversations).checkpointAndMarkRead(thread.id(), NOW);
      assertThat(thread.isOwnerAdmin()).isTrue();
    }
    verify(conversations, never()).save(any());
    assertThat(current.isBotPaused()).isTrue();
    verify(ownerActions, never()).cancel(any(), any());
  }

  @Test
  void unlinkWithoutAnOwnerThreadJustClearsThePhone() {
    Bot bot = linkedBotWithOwnerThreads();

    service.unlink(OWNER, BOT_ID);

    assertThat(bot.hasVerifiedAdminPhone()).isFalse();
    verify(bots).save(bot);
    verify(codes).delete(BOT_ID);
    verify(conversations, never()).checkpointAndMarkRead(any(), any());
  }

  /** A YES-gated action must not outlive the admin context: left in place, a relink within its
   *  10-minute TTL followed by "YES" would fire something the owner can no longer see. Voided
   *  through the use case so the ledger records it, exactly as resetContext and /reset do. */
  @Test
  void unlinkCancelsALivePendingActionOnTheRecord() {
    Conversation thread = adminThread();
    Bot bot = linkedBotWithOwnerThreads(thread);
    PendingOwnerAction pending = new PendingOwnerAction(
        thread.id(), "send_email", Map.of("to", "x@y.com", "subject", "s", "body", "b"),
        "resumen", NOW.plusSeconds(300));
    when(pendingOwnerActions.findActiveByConversation(thread.id(), NOW))
        .thenReturn(Optional.of(pending));

    service.unlink(OWNER, BOT_ID);

    verify(pendingOwnerActions).delete(thread.id());
    verify(ownerActions).cancel(bot, pending);
    verify(ownerActions, never()).execute(any(), any());
  }

  /** A queued or running background task must not outlive the admin context either: the worker
   *  would finish and report to a number that is no longer the owner's line. Cancelled through
   *  the entity so the row records why it stopped. */
  @Test
  void unlinkCancelsTheActiveBackgroundTask() {
    Conversation thread = adminThread();
    Bot bot = linkedBotWithOwnerThreads(thread);
    OwnerTask running =
        OwnerTask.queue(OwnerTaskId.of("t-1"), bot.id(), thread.id(), "goal", NOW);
    when(ownerTasks.findActiveByConversation(thread.id())).thenReturn(Optional.of(running));

    service.unlink(OWNER, BOT_ID);

    assertThat(running.status()).isEqualTo(OwnerTask.Status.CANCELLED);
    verify(ownerTasks).save(running);
  }

  /** set_owner_reminder rows fire from SendOneShotRemindersService by the thread's kind, which
   *  stays OWNER_ADMIN — so an unfired one would still be delivered, verbatim, to a number that
   *  is no longer the owner's line. One bulk delete per thread, nothing loaded. */
  @Test
  void unlinkDeletesEveryPendingOwnerReminderOnEachThread() {
    Conversation thread = adminThread();
    linkedBotWithOwnerThreads(thread);

    service.unlink(OWNER, BOT_ID);

    verify(oneShotReminders).deletePendingByConversation(thread.id());
  }

  /** There is no transaction around this (core-application keeps transaction libraries off
   *  its classpath, and a REQUIRED unit would be poisoned by the ledger's swallowed failure —
   *  see the class comment). So the order is what makes a partial run harmless: every step
   *  before the last is idempotent and safe to repeat on a retry, and the phone is cleared
   *  LAST — a crash before it leaves the link intact and the owner clicks Unlink again. */
  @Test
  void unlinkTearsDownInAnIdempotentOrderAndClearsThePhoneLast() {
    Conversation thread = adminThread();
    Bot bot = linkedBotWithOwnerThreads(thread);
    PendingOwnerAction pending = new PendingOwnerAction(
        thread.id(), "send_email", Map.of("to", "x@y.com", "subject", "s", "body", "b"),
        "resumen", NOW.plusSeconds(300));
    when(pendingOwnerActions.findActiveByConversation(thread.id(), NOW))
        .thenReturn(Optional.of(pending));
    OwnerTask running =
        OwnerTask.queue(OwnerTaskId.of("t-1"), BOT_ID, thread.id(), "goal", NOW);
    when(ownerTasks.findActiveByConversation(thread.id())).thenReturn(Optional.of(running));

    service.unlink(OWNER, BOT_ID);

    org.mockito.InOrder order = org.mockito.Mockito.inOrder(
        oneShotReminders, conversations, pendingOwnerActions, ownerActions, ownerTasks, codes,
        bots);
    order.verify(oneShotReminders).deletePendingByConversation(thread.id());
    order.verify(conversations).checkpointAndMarkRead(thread.id(), NOW);
    order.verify(pendingOwnerActions).delete(thread.id());
    order.verify(ownerActions).cancel(bot, pending);
    order.verify(ownerTasks).save(running);
    order.verify(codes).delete(BOT_ID);
    order.verify(bots).save(bot);
  }

  /** The ledger append inside ExecuteOwnerActionUseCase.cancel is best-effort by design
   *  (OwnerAgentService.record swallows its own failures); a failure there must not leave the
   *  phone linked with the rest of the teardown already done. */
  @Test
  void unlinkStillClearsThePhoneWhenTheLedgerCancelThrows() {
    Conversation thread = adminThread();
    Bot bot = linkedBotWithOwnerThreads(thread);
    PendingOwnerAction pending = new PendingOwnerAction(
        thread.id(), "send_email", Map.of("to", "x@y.com", "subject", "s", "body", "b"),
        "resumen", NOW.plusSeconds(300));
    when(pendingOwnerActions.findActiveByConversation(thread.id(), NOW))
        .thenReturn(Optional.of(pending));
    when(ownerActions.cancel(bot, pending)).thenThrow(new RuntimeException("ledger down"));

    service.unlink(OWNER, BOT_ID);

    assertThat(bot.hasVerifiedAdminPhone()).isFalse();
    verify(bots).save(bot);
    verify(codes).delete(BOT_ID);
  }

  @Test
  void unlinkByANonOwnerIsRejected() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    assertThatThrownBy(() -> service.unlink(STRANGER, BOT_ID))
        .isInstanceOf(BotOwnershipException.class);
    verify(codes, never()).delete(any());
  }

  // ── Reset the admin agent's memory ──────────────────────────────────────────────────────

  @Test
  void resetContextCheckpointsTheAdminThreadSoPriorTurnsLeaveTheModelsView() {
    Conversation thread = adminThread();
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findByBotIdAndKind(BOT_ID, ConversationKind.OWNER_ADMIN))
        .thenReturn(Optional.of(thread));
    when(pendingOwnerActions.findActiveByConversation(thread.id(), NOW)).thenReturn(Optional.empty());

    service.resetContext(OWNER, BOT_ID);

    assertThat(thread.contextCheckpointAt()).contains(NOW);
    assertThat(thread.recentMessagesForAiContext(50)).isEmpty();
    // The bubbles themselves stay: only the model's view of them is cleared.
    assertThat(thread.messages()).hasSize(1);
    verify(conversations).save(thread);
    verify(ownerActions, never()).cancel(any(), any());
  }

  @Test
  void resetContextCancelsALivePendingActionOnTheRecord() {
    Conversation thread = adminThread();
    Bot bot = bot();
    PendingOwnerAction pending = new PendingOwnerAction(
        thread.id(), "send_email", Map.of("to", "x@y.com", "subject", "s", "body", "b"),
        "resumen", NOW.plusSeconds(300));
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndKind(BOT_ID, ConversationKind.OWNER_ADMIN))
        .thenReturn(Optional.of(thread));
    when(pendingOwnerActions.findActiveByConversation(thread.id(), NOW)).thenReturn(Optional.of(pending));

    service.resetContext(OWNER, BOT_ID);

    // Settled through the use case so the CANCELLED ledger entry is written; a stale "reply
    // YES" must not outlive the context the owner can no longer see.
    verify(pendingOwnerActions).delete(thread.id());
    verify(ownerActions).cancel(bot, pending);
    verify(ownerActions, never()).execute(any(), any());
    assertThat(thread.contextCheckpointAt()).contains(NOW);
  }

  @Test
  void resetContextWithoutAnAdminThreadIsANoOp() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findByBotIdAndKind(BOT_ID, ConversationKind.OWNER_ADMIN))
        .thenReturn(Optional.empty());

    service.resetContext(OWNER, BOT_ID);

    verify(conversations, never()).save(any());
  }

  @Test
  void resetContextByANonOwnerIsRejected() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    assertThatThrownBy(() -> service.resetContext(STRANGER, BOT_ID))
        .isInstanceOf(BotOwnershipException.class);
    verify(conversations, never()).findByBotIdAndKind(any(), any());
  }

  @Test
  void aBotWithNoLinkedPhoneCannotMintBecauseWhatsappAdminIsFrozen() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    assertThatThrownBy(() -> service.mint(OWNER, BOT_ID))
        .isInstanceOfSatisfying(com.expressai.domain.exception.AssistantConflictException.class,
            ex -> assertThat(ex.code()).isEqualTo("whatsapp_admin_frozen"));
    org.mockito.Mockito.verifyNoInteractions(codes);
  }
}
