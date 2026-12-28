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

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.port.in.BotAdminLinkUseCase.LinkStatus;
import com.expressai.application.port.in.BotAdminLinkUseCase.MintedCode;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.application.service.support.AdminLinkAlerts;
import com.expressai.application.service.support.OwnerPhoneTeardown;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerTask;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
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
  @Mock private ConversationRepository conversations;
  @Mock private AssistantProposalRepository proposals;
  @Mock private OwnerActionLogRepository ledger;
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
    ProposalDecisions decisions = new ProposalDecisions(proposals, ledger, () -> "log");
    service = new BotAdminLinkService(codes, bots, notifier, conversations, decisions, clock,
        new OwnerPhoneTeardown(conversations, oneShotReminders, decisions, ownerTasks),
        new AdminLinkAlerts(users, notifier, "https://app.example.test"), OwnerFixtures.OFF, (id, change) -> change.get());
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
    linked.attachWhatsappPhoneNumber("pn", null, NOW);
    when(notifier.available()).thenReturn(true);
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
    bot.attachWhatsappPhoneNumber("pn", null, NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(notifier.available()).thenReturn(true);

    LinkStatus status = service.status(OWNER, BOT_ID);

    assertThat(status.linked()).isTrue();
    assertThat(status.relayOnly()).isFalse();
    assertThat(status.maskedPhone()).endsWith("222");
    assertThat(status.maskedPhone()).doesNotContain("34670111");
    assertThat(status.verifiedAt()).isEqualTo(NOW.minusSeconds(600));
    assertThat(status.whatsappConnected()).isTrue();
    assertThat(status.confirmationEmailAvailable()).isTrue();
  }

  @Test
  void statusReportsMissingPrerequisitesOnABareBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    LinkStatus status = service.status(OWNER, BOT_ID);

    assertThat(status.linked()).isFalse();
    assertThat(status.maskedPhone()).isNull();
    assertThat(status.whatsappConnected()).isFalse();
    assertThat(status.confirmationEmailAvailable()).isFalse();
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
    verify(ledger, never()).append(any());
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

  private void twoProposals(Conversation thread) {
    when(proposals.findPendingByThread(thread.id())).thenReturn(List.of(
        AssistantProposal.pending("p1", BOT_ID, thread.id(), AssistantProposal.Kind.SEND_EMAIL,
            Map.of(), "first", NOW),
        AssistantProposal.pending("p2", BOT_ID, thread.id(), AssistantProposal.Kind.CONFIGURE_AUTOMATION,
            Map.of(), "second", NOW)));
    when(proposals.decide(anyString(), eq(AssistantProposal.Status.CANCELLED), eq(NOW)))
        .thenReturn(true);
  }

  private void verifyBothDeclined(Conversation thread) {
    verify(proposals).decide("p1", AssistantProposal.Status.CANCELLED, NOW);
    verify(proposals).decide("p2", AssistantProposal.Status.CANCELLED, NOW);
    verify(ledger, org.mockito.Mockito.times(2)).append(org.mockito.ArgumentMatchers.argThat(
        entry -> entry.conversationId().equals(thread.id())
            && entry.status() == OwnerActionRecord.Status.CANCELLED));
  }

  @Test
  void unlinkCancelsALivePendingActionOnTheRecord() {
    Conversation thread = adminThread();
    Conversation dashboard = Conversation.startDashboard(ConversationId.of("dashboard"), BOT_ID,
        WhatsappJid.ofDashboard(BOT_ID.value()), NOW);
    linkedBotWithOwnerThreads(thread, dashboard);
    twoProposals(thread);

    service.unlink(OWNER, BOT_ID);

    verify(proposals, never()).findPendingByThread(dashboard.id());
    verifyBothDeclined(thread);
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

    verify(ownerTasks).cancelActive(running.id(), NOW);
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
    twoProposals(thread);
    OwnerTask running =
        OwnerTask.queue(OwnerTaskId.of("t-1"), BOT_ID, thread.id(), "goal", NOW);
    when(ownerTasks.findActiveByConversation(thread.id())).thenReturn(Optional.of(running));

    service.unlink(OWNER, BOT_ID);

    org.mockito.InOrder order = org.mockito.Mockito.inOrder(
        oneShotReminders, conversations, proposals, ledger, ownerTasks, codes,
        bots);
    order.verify(oneShotReminders).deletePendingByConversation(thread.id());
    order.verify(conversations).checkpointAndMarkRead(thread.id(), NOW);
    order.verify(proposals).decide("p2", AssistantProposal.Status.CANCELLED, NOW);
    order.verify(ledger).append(any());
    order.verify(ownerTasks).cancelActive(running.id(), NOW);
    order.verify(codes).delete(BOT_ID);
    order.verify(bots).save(bot);
  }

  @Test
  void unlinkStillClearsThePhoneWhenTheLedgerCancelThrows() {
    Conversation thread = adminThread();
    Bot bot = linkedBotWithOwnerThreads(thread);
    twoProposals(thread);
    org.mockito.Mockito.doThrow(new RuntimeException("ledger down")).when(ledger).append(any());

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

    service.resetContext(OWNER, BOT_ID);

    assertThat(thread.contextCheckpointAt()).contains(NOW);
    assertThat(thread.recentMessagesForAiContext(50)).isEmpty();
    // The bubbles themselves stay: only the model's view of them is cleared.
    assertThat(thread.messages()).hasSize(1);
    verify(conversations).save(thread);
    verify(ledger, never()).append(any());
  }

  @Test
  void resetContextCancelsALivePendingActionOnTheRecord() {
    Conversation thread = adminThread();
    Bot bot = bot();
    bot.linkAdminPhone("34670111222", NOW);
    twoProposals(thread);
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(BOT_ID, thread.jid()))
        .thenReturn(Optional.of(thread));

    service.resetContext(OWNER, BOT_ID);

    verifyBothDeclined(thread);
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
  void eachMissingPrerequisiteRefusesMintWithASpecificConflict() {
    Bot bot = bot();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    refused("whatsapp_not_connected");
    bot.attachWhatsappPhoneNumber("pn", null, NOW);
    bot.setInboundRelayOnly(true, NOW);
    assertThat(service.status(OWNER, BOT_ID).relayOnly()).isTrue();
    refused("relay_only");
    bot.setInboundRelayOnly(false, NOW);
    assertThat(service.status(OWNER, BOT_ID).confirmationEmailAvailable()).isFalse();
    refused("confirmation_email_unavailable");
    org.mockito.Mockito.verifyNoInteractions(codes);
  }

  private void refused(String code) {
    assertThatThrownBy(() -> service.mint(OWNER, BOT_ID))
        .isInstanceOfSatisfying(com.expressai.domain.exception.AssistantConflictException.class,
            ex -> assertThat(ex.code()).isEqualTo(code));
  }

  @Test
  void sameNotificationAndLoginMailboxReceivesOnlyOneAlert() {
    Bot bot = linkedBotWithOwnerThreads();
    bot.setNotificationEmail(Email.of("login@example.com"), NOW);
    service.unlink(OWNER, BOT_ID);
    verify(notifier).send(eq("login@example.com"), any(), any());
    org.mockito.Mockito.verifyNoMoreInteractions(notifier);
  }

  @Test
  void differentMailboxesBothReceiveTheUnlinkAlert() {
    Bot bot = linkedBotWithOwnerThreads();
    bot.setNotificationEmail(Email.of("alerts@example.com"), NOW);
    service.unlink(OWNER, BOT_ID);
    verify(notifier).send(eq("login@example.com"), any(), any());
    verify(notifier).send(eq("alerts@example.com"), any(), any());
  }

  @Test void aManagerForAnotherAccountLeavesPerAssistantCodesWorking() {
    Bot bot = bot();
    bot.attachWhatsappPhoneNumber("pn", null, NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(bots.findById(BotId.of("sales"))).thenReturn(Optional.of(
        Bot.create(BotId.of("sales"), UserId.of("operator"), "Sales", "p", NOW)));
    when(notifier.available()).thenReturn(true);
    when(clock.now()).thenReturn(NOW);
    var decisions = new ProposalDecisions(proposals, ledger, () -> "l");
    service = new BotAdminLinkService(codes, bots, notifier, conversations, decisions, clock,
        new OwnerPhoneTeardown(conversations, oneShotReminders, decisions, ownerTasks),
        new AdminLinkAlerts(users, notifier, "https://app.test"),
        new ManagerNumber("meta", "34999", "", "sales"), (id, change) -> change.get());
    assertThat(service.mint(OWNER, BOT_ID).code()).matches("[0-9]{6}");
    verify(codes).put(eq(BOT_ID), any(), any());
  }

  @Test void managerDisablesNewPerAssistantCodesButKeepsLegacyAccess() {
    Bot bot = bot();
    bot.attachWhatsappPhoneNumber("pn", null, NOW);
    bot.linkAdminPhone("34555", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    var decisions = new ProposalDecisions(proposals, ledger, () -> "l");
    service = new BotAdminLinkService(codes, bots, notifier, conversations, decisions, clock,
        new OwnerPhoneTeardown(conversations, oneShotReminders, decisions, ownerTasks),
        new AdminLinkAlerts(users, notifier, "https://app.test"),
        new ManagerNumber("meta", "34999", ""), (id, change) -> change.get());
    assertThatThrownBy(() -> service.mint(OWNER, BOT_ID))
        .isInstanceOf(com.expressai.domain.exception.AssistantConflictException.class);
    assertThat(service.status(OWNER, BOT_ID).linked()).isTrue();
    verify(codes, never()).put(any(), any(), any());
  }
}
