package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ConfigureAutomationUseCase;
import com.expressai.application.port.in.ExecuteOwnerActionUseCase;
import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotKnowledgeEntryRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.application.service.support.InstructionEdits;
import com.expressai.application.service.support.ManagerProposals;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.application.service.support.ProposalDrafts;
import com.expressai.domain.entity.AssistantProposal.Kind;
import com.expressai.domain.entity.AssistantProposal.Status;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.AssistantNotFoundException;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.BusinessProfile;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AssistantProposalServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
  private static final UserId OWNER = UserId.of("u_1");
  private static final BotId BOT = BotId.of("b_1");

  private final BotRepository bots = mock(BotRepository.class);
  private final BotKnowledgeEntryRepository entries = mock(BotKnowledgeEntryRepository.class);
  private final ExecuteOwnerActionUseCase ownerActions = mock(ExecuteOwnerActionUseCase.class);
  private final ConfigureAutomationUseCase automations = mock(ConfigureAutomationUseCase.class);
  private final OwnerActionLogRepository actionLog = mock(OwnerActionLogRepository.class);
  private final ConversationRepository conversations = mock(ConversationRepository.class);
  private final OwnerThreadMessenger messenger = mock(OwnerThreadMessenger.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final Clock clock = mock(Clock.class);
  private final FakeProposals proposals = new FakeProposals();
  private AssistantProposalService service;
  private final InstructionVersionRepository versions = mock(InstructionVersionRepository.class);
  private final ProductFlavorPolicy flavor = new ProductFlavorPolicy("EXPRESSAI");
  private final ManagerProposals manager =
      new ManagerProposals(versions, flavor, new ProposalDrafts(proposals, () -> "p"));
  private final UpdateBotSettingsService settings = new UpdateBotSettingsService(bots, clock,
      flavor, mock(RefreshWebsiteKnowledgeUseCase.class), mock(WabaAppSubscriptionGateway.class),
      org.mockito.Mockito.mock(com.expressai.application.port.out.WabaPhoneNumberDirectory.class), versions, () -> "v", (id, change) -> change.get());
  private final Bot bot = Bot.create(BOT, OWNER, "S", "p", NOW);
  private final WhatsappJid phone = WhatsappJid.of("34600111222@s.whatsapp.net");
  private final Conversation whatsapp = Conversation.start(ConversationId.of("c_phone"), BOT, phone, NOW);

  @BeforeEach
  void setUp() {
    service = new AssistantProposalService(bots, proposals, entries, ownerActions, automations,
        new ProposalDecisions(proposals, actionLog, ids), conversations, messenger, ids, clock, settings,
        OwnerFixtures.lines(conversations), mock(DashboardTools.class));
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    bot.linkAdminPhone("34600111222", NOW);
    whatsapp.markOwnerAdmin();
    when(conversations.findById(whatsapp.id())).thenReturn(Optional.of(whatsapp));
    Conversation dashboard = Conversation.startDashboard(ConversationId.of("c_dash"), BOT,
        WhatsappJid.ofDashboard(BOT.value()), NOW);
    when(conversations.findById(dashboard.id())).thenReturn(Optional.of(dashboard));
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("id_1");
    when(ownerActions.run(any(), any()))
        .thenReturn(new ExecuteOwnerActionUseCase.Outcome(true, "sent"));
  }

  private void pending(String id, Kind kind, Map<String, Object> payload) {
    proposals.insert(AssistantProposal.pending(
        id, BOT, ConversationId.of("c_dash"), kind, payload, "summary of " + id, NOW));
  }

  private OwnerActionRecord recorded() {
    ArgumentCaptor<OwnerActionRecord> record = ArgumentCaptor.forClass(OwnerActionRecord.class);
    verify(actionLog).append(record.capture());
    return record.getValue();
  }

  @Test
  void approvingTwiceSendsTheEmailOnce() {
    pending("p_1", Kind.SEND_EMAIL, Map.of("to", "a@b.es", "subject", "s", "body", "b"));

    assertThat(service.approve(OWNER, BOT, "p_1", null).status()).isEqualTo(Status.EXECUTED);
    assertThatThrownBy(() -> service.approve(OWNER, BOT, "p_1", null))
        .isInstanceOf(AssistantConflictException.class);

    verify(ownerActions, times(1)).run(any(), any());
  }

  @Test
  void aRefusedSendIsNotShownAsDone() {
    pending("p_1", Kind.SEND_EMAIL, Map.of("to", "a@b.es"));
    when(ownerActions.run(any(), any()))
        .thenReturn(new ExecuteOwnerActionUseCase.Outcome(false, "daily cap"));

    assertThat(service.approve(OWNER, BOT, "p_1", null).status()).isEqualTo(Status.FAILED);
  }

  @Test
  void decliningRunsNothingAndIsRecordedAsCancelled() {
    pending("p_1", Kind.CONFIGURE_AUTOMATION, Map.of("key", "k", "values", Map.of("on", true)));

    assertThat(service.decline(OWNER, BOT, "p_1").status()).isEqualTo(Status.CANCELLED);

    verifyNoInteractions(automations, ownerActions, entries);
    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.CANCELLED);
  }

  @Test
  void anApprovedKnowledgeEntryKeepsTheOwnersEdit() {
    proposals.insert(AssistantProposal.pending("p_1", BOT, ConversationId.of("c_dash"),
        Kind.ADD_KNOWLEDGE_ENTRY, Map.of("title", "Parking", "body", "?"),
        "Add: Parking\n\n?", NOW));

    service.approve(OWNER, BOT, "p_1", "Free parking behind the shop.");

    ArgumentCaptor<BotKnowledgeEntry> entry = ArgumentCaptor.forClass(BotKnowledgeEntry.class);
    verify(entries).save(entry.capture());
    assertThat(entry.getValue().body()).isEqualTo("Free parking behind the shop.");
    assertThat(entry.getValue().source()).isEqualTo(BotKnowledgeEntry.Source.SUPERVISOR);
    assertThat(proposals.findById("p_1").orElseThrow().text("body"))
        .isEqualTo("Free parking behind the shop.");
    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.EXECUTED);
    // The card and the ledger state the approved text, not the proposed one.
    assertThat(recorded().summary()).isEqualTo("Add: Parking\n\nFree parking behind the shop.");
  }

  @Test
  void anOldProposalExpiresAndCanNoLongerRun() {
    pending("p_1", Kind.SEND_EMAIL, Map.of("to", "a@b.es"));
    when(clock.now()).thenReturn(NOW.plus(AssistantProposal.TTL));

    assertThat(service.expire()).isEqualTo(1);
    assertThatThrownBy(() -> service.approve(OWNER, BOT, "p_1", null))
        .isInstanceOf(AssistantConflictException.class);

    assertThat(proposals.findById("p_1").orElseThrow().status()).isEqualTo(Status.EXPIRED);
    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.EXPIRED);
    verifyNoInteractions(ownerActions);
  }

  @Test
  void approvingACalendarChangeUsesTheResolvedEvent() {
    pending("p_1", Kind.UPDATE_CALENDAR_EVENT,
        Map.of("event_id", "ev-1", "new_start", "2027-03-15T11:00", "new_end", "2027-03-15T12:00"));

    assertThat(service.approve(OWNER, BOT, "p_1", null).status()).isEqualTo(Status.EXECUTED);

    ArgumentCaptor<com.expressai.domain.entity.PendingOwnerAction> action =
        ArgumentCaptor.forClass(com.expressai.domain.entity.PendingOwnerAction.class);
    verify(ownerActions).run(any(), action.capture());
    assertThat(action.getValue().tool()).isEqualTo("update_calendar_event");
    assertThat(action.getValue().args()).containsEntry("event_id", "ev-1")
        .containsEntry("new_start", "2027-03-15T11:00");
  }

  @Test
  void aCalendarChangeGoogleRefusedIsNotShownAsDone() {
    pending("p_1", Kind.CANCEL_CALENDAR_EVENT, Map.of("event_id", "ev-1"));
    when(ownerActions.run(any(), any()))
        .thenReturn(new ExecuteOwnerActionUseCase.Outcome(false, "event gone"));

    assertThat(service.approve(OWNER, BOT, "p_1", null).status()).isEqualTo(Status.FAILED);
  }

  @Test
  void decliningACalendarChangeRunsNothingAndIsRecordedAsCancelled() {
    pending("p_1", Kind.CANCEL_CALENDAR_EVENT, Map.of("event_id", "ev-1"));

    assertThat(service.decline(OWNER, BOT, "p_1").status()).isEqualTo(Status.CANCELLED);

    verifyNoInteractions(ownerActions);
    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.CANCELLED);
    assertThat(recorded().tool()).isEqualTo("cancel_calendar_event");
  }

  @Test
  void anOldCalendarProposalExpiresAndCanNoLongerRun() {
    pending("p_1", Kind.UPDATE_CALENDAR_EVENT, Map.of("event_id", "ev-1"));
    when(clock.now()).thenReturn(NOW.plus(AssistantProposal.TTL));

    assertThat(service.expire()).isEqualTo(1);
    assertThatThrownBy(() -> service.approve(OWNER, BOT, "p_1", null))
        .isInstanceOf(AssistantConflictException.class);

    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.EXPIRED);
    verifyNoInteractions(ownerActions);
  }

  @Test
  void someoneElseOrAnotherAssistantGetsNotFound() {
    pending("p_1", Kind.SEND_EMAIL, Map.of("to", "a@b.es"));

    assertThatThrownBy(() -> service.approve(UserId.of("u_2"), BOT, "p_1", null))
        .isInstanceOf(BotNotFoundException.class);
    assertThatThrownBy(() -> service.approve(OWNER, BOT, "nope", null))
        .isInstanceOf(AssistantNotFoundException.class);
    verify(ownerActions, never()).run(any(), eq(null));
  }

  private void phoneProposal(String id, Kind kind) {
    proposals.insert(AssistantProposal.pending(id, BOT, whatsapp.id(), kind, Map.of(), id, NOW));
  }

  @Test
  void whatsappApprovalReportsTheSendAndTheSecondTapRunsNothing() {
    bot.setLanguage("en", NOW);
    phoneProposal("p", Kind.SEND_EMAIL);
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isTrue();
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isTrue();
    assertThat(proposals.rows.get("p").status()).isEqualTo(Status.EXECUTED);
    verify(ownerActions).run(eq(bot), any());
    verify(messenger).post(bot, whatsapp, "sent", NOW, true);
    verify(messenger).post(bot, whatsapp, "Already decided.", NOW, false);
  }

  @Test
  void declineCancelsOnlyTheNamedProposalAndReportsIt() {
    phoneProposal("a", Kind.CANCEL_CALENDAR_EVENT);
    phoneProposal("b", Kind.SEND_EMAIL);
    assertThat(service.settleWhatsapp(BOT, phone, "a", false, NOW)).isTrue();
    assertThat(proposals.rows.get("a").status()).isEqualTo(Status.CANCELLED);
    assertThat(proposals.rows.get("b").status()).isEqualTo(Status.PENDING);
    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.CANCELLED);
    verify(messenger).post(eq(bot), eq(whatsapp), org.mockito.ArgumentMatchers.contains("rechazada"),
        eq(NOW), eq(false));
    verifyNoInteractions(ownerActions);
  }

  @Test
  void oldButtonsReportExpiryBeforeAndAfterTheSweepOnceOnTheLedger() {
    phoneProposal("a", Kind.SEND_EMAIL);
    Instant later = NOW.plusSeconds(8 * 86400);
    when(clock.now()).thenReturn(later);
    service.settleWhatsapp(BOT, phone, "a", true, NOW);
    assertThat(service.expire()).isZero();
    service.settleWhatsapp(BOT, phone, "a", false, NOW);
    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.EXPIRED);
    verify(messenger, times(2)).post(eq(bot), eq(whatsapp),
        org.mockito.ArgumentMatchers.contains("caducado"), eq(later), eq(false));
    verifyNoInteractions(ownerActions);
  }

  @Test
  void aButtonAfterResetCannotReviveAProposal() {
    phoneProposal("p", Kind.SEND_EMAIL);
    new ProposalDecisions(proposals, actionLog, ids).declineWhatsapp(bot, whatsapp, NOW);
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isTrue();
    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.CANCELLED);
    verifyNoInteractions(ownerActions);
    verify(messenger).post(bot, whatsapp, "Ya se ha decidido.", NOW, false);
  }

  @Test
  void rejectsWrongBotThreadSenderAndUnlinkedPhoneEvenWithAStickyOwnerThread() {
    pending("dashboard", Kind.SEND_EMAIL, Map.of());
    phoneProposal("p", Kind.SEND_EMAIL);
    proposals.insert(AssistantProposal.pending("other", BotId.of("b_other"), whatsapp.id(),
        Kind.SEND_EMAIL, Map.of(), "other", NOW));
    assertThat(service.settleWhatsapp(BOT, phone, "other", true, NOW)).isFalse();
    assertThat(service.settleWhatsapp(BOT, phone, "dashboard", true, NOW)).isFalse();
    assertThat(service.settleWhatsapp(BOT, phone, "missing", true, NOW)).isFalse();
    assertThatThrownBy(() -> service.approve(OWNER, BOT, "p", null))
        .isInstanceOf(AssistantNotFoundException.class);
    WhatsappJid replacement = WhatsappJid.of("34600333444@s.whatsapp.net");
    bot.linkAdminPhone("34600333444", NOW);
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isFalse();
    assertThat(service.settleWhatsapp(BOT, replacement, "p", true, NOW)).isFalse();
    bot.unlinkAdminPhone(NOW);
    assertThat(service.settleWhatsapp(BOT, phone, "p", false, NOW)).isFalse();
    assertThat(proposals.rows.values()).allMatch(p -> p.status() == Status.PENDING);
    verifyNoInteractions(ownerActions, actionLog, messenger);
  }

  @Test
  void anAutomationIsConfiguredExactlyOnceAfterExplicitApproval() {
    new ProposalDrafts(proposals, () -> "p").automationChange(bot, whatsapp,
        Map.of("key", "daily-reminder", "values", Map.of("time", "09:00")), NOW,
        draft -> assertThat(draft.summary()).contains("09:00"));
    verifyNoInteractions(automations);
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isTrue();
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isTrue();
    verify(automations).configure(new ConfigureAutomationUseCase.Command(
        OWNER, BOT, "daily-reminder", Map.of("time", "09:00")));
    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.EXECUTED);
  }

  /** In memory, so the compare-and-set behaves like the real one. */
  static final class FakeProposals implements AssistantProposalRepository {
    private final Map<String, AssistantProposal> rows = new LinkedHashMap<>();

    @Override
    public void insert(AssistantProposal p) {
      rows.put(p.id(), p);
    }

    @Override
    public Optional<AssistantProposal> findById(String id) {
      return Optional.ofNullable(rows.get(id));
    }

    @Override
    public List<AssistantProposal> findRecentByThread(ConversationId thread, int limit) {
      return List.copyOf(rows.values());
    }

    @Override
    public List<AssistantProposal> findPendingByThread(ConversationId thread) {
      return rows.values().stream().filter(p -> p.ownerConversationId().equals(thread)
          && p.status() == Status.PENDING).toList();
    }

    @Override
    public List<AssistantProposal> findPendingExpiredBy(Instant now) {
      return rows.values().stream()
          .filter(p -> p.status() == Status.PENDING && !p.expiresAt().isAfter(now))
          .toList();
    }

    @Override
    public boolean decide(String id, Status to, Instant at) {
      if (rows.get(id).status() != Status.PENDING) {
        return false;
      }
      finish(id, to, at);
      return true;
    }

    @Override
    public void finish(String id, Status to, Instant at) {
      AssistantProposal p = rows.get(id);
      rows.put(id, new AssistantProposal(p.id(), p.botId(), p.ownerConversationId(), p.kind(),
          p.payload(), p.summary(), to, p.createdAt(), p.expiresAt(), at));
    }

    @Override
    public void updateContent(String id, Map<String, Object> payload, String summary) {
      AssistantProposal p = rows.get(id);
      rows.put(id, new AssistantProposal(p.id(), p.botId(), p.ownerConversationId(), p.kind(),
          payload, summary, p.status(), p.createdAt(), p.expiresAt(), p.decidedAt()));
    }
  }

  @Test
  void whatsappApprovalAppliesExactlyTheShownPassageOnceAndKeepsHistory() {
    String original = "Be polite.\nWe close at 8 every day\nKeep this.";
    String after = "We close at 6 on Fridays and at 8 otherwise";
    bot.changePersonality(original, NOW);
    bot.setLanguage("en", NOW);
    whatsapp.appendUserMessage(com.expressai.domain.id.MessageId.of("m"), "Friday", NOW);
    var edit = Map.of("old_text", "We close at 8 every day", "new_text", after);
    String response = manager.stage(bot, whatsapp, new ToolCall("propose_instructions_edit",
        Map.of("edits", List.of(edit))), NOW, p -> {});
    assertThat(response).contains("proposalId=p", "Before", "After", after, edit.get("old_text"))
        .doesNotContain("Be polite", "Keep this");
    String expected = "Be polite.\n" + after + "\nKeep this.";
    assertThat(proposals.rows.get("p").payload()).containsOnlyKeys("changes", "result", "baseHash")
        .containsEntry("result", expected).containsEntry("baseHash", InstructionEdits.hash(original))
        .containsEntry("changes", List.of(Map.of("before", edit.get("old_text"), "after", after)));
    assertThat(bot.personality()).isEqualTo(original);
    verify(bots, never()).save(any());
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isTrue();
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isTrue();
    assertThat(proposals.rows.get("p").status()).isEqualTo(Status.EXECUTED);
    assertThat(recorded().status()).isEqualTo(OwnerActionRecord.Status.EXECUTED);
    assertThat(bot.personality()).isEqualTo(expected);
    assertThat(whatsapp.messages()).hasSize(1);
    verify(versions).insert(new InstructionVersion("v", BOT, original, Source.MANAGER, NOW));
    verify(bots).save(bot);
  }

  @Test
  void staleOnlyAtTheSettingsReloadFailsAndAsksAgain() {
    bot.setLanguage("en", NOW);
    pending("p", Kind.EDIT_INSTRUCTIONS,
        Map.of("result", "new", "baseHash", InstructionEdits.hash("p")));
    Bot live = Bot.create(BOT, OWNER, "S", "hand edit", NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot), Optional.of(live));
    assertThat(service.approve(OWNER, BOT, "p", null).status()).isEqualTo(Status.FAILED);
    assertThat(live.personality()).isEqualTo("hand edit");
    verify(bots, never()).save(any());
    verifyNoInteractions(versions);
    assertThat(recorded().detail()).contains("out of date", "ask me again");
    verify(messenger).post(eq(bot), any(), org.mockito.ArgumentMatchers.contains("ask me again"),
        eq(NOW), eq(true));
  }

  @Test
  void undoProposesNewestAndRestoresOnlyAfterApproval() {
    bot.changePersonality("A\nnew\nB", NOW);
    var version = new InstructionVersion("old", BOT, "A\nold\nB", Source.OWNER, NOW);
    when(versions.recent(BOT, 1)).thenReturn(List.of(version));
    assertThat(manager.stage(bot, whatsapp, new ToolCall("propose_instructions_restore", Map.of()),
        NOW, p -> {})).contains("Antes «new»", "Después «old»");
    assertThat(proposals.rows.get("p").payload()).containsOnlyKeys(
        "versionId", "baseHash", "changes", "result").containsEntry("versionId", "old")
        .containsEntry("changes", List.of(Map.of("before", "new\n", "after", "old\n")));
    assertThat(bot.personality()).isEqualTo("A\nnew\nB");
    service.settleWhatsapp(BOT, phone, "p", true, NOW);
    assertThat(bot.personality()).isEqualTo(version.body());
    verify(versions).insert(new InstructionVersion("v", BOT, "A\nnew\nB", Source.RESTORE, NOW));
  }

  @Test
  void partialProfileKeepsFieldsFromTheApprovalReload() {
    var values = Map.of("street", "Calle Mayor 12", "language", "en", "name", "Luna",
        "timezone", "America/New_York");
    manager.stage(bot, whatsapp, new ToolCall("propose_settings_change", Map.of("values", values)),
        NOW, p -> {});
    var draft = proposals.rows.get("p");
    assertThat(draft.payload()).containsOnlyKeys("values", "changes").containsEntry("values", values);
    assertThat(draft.summary()).contains("Calle Mayor 12", "Antes", "Después", "Nombre", "Zona horaria");
    assertThat(bot.businessProfile()).isEqualTo(BusinessProfile.EMPTY);
    Bot live = Bot.create(BOT, OWNER, "S", "p", NOW);
    live.setBusinessProfile(new BusinessProfile(null, null, null, "Madrid", "12345",
        null, null, null), NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot), Optional.of(live));
    service.settleWhatsapp(BOT, phone, "p", true, NOW);
    assertThat(live.businessProfile().city()).isEqualTo("Madrid");
    assertThat(live.businessProfile().postalCode()).isEqualTo("12345");
    assertThat(live.businessProfile().street()).isEqualTo("Calle Mayor 12");
    assertThat(live.language()).isEqualTo("en");
    assertThat(live.name()).isEqualTo("Luna");
    assertThat(live.timezone()).isEqualTo("America/New_York");
    verify(bots).save(live);
    verify(bots, never()).save(bot);
    verifyNoInteractions(versions);
  }

  @Test
  void aSettingEditedByHandWhileWaitingIsKept() {
    bot.setLanguage("en", NOW);
    bot.setBusinessProfile(new BusinessProfile(null, null, "A", null, null, null, null, null), NOW);
    manager.stage(bot, whatsapp, new ToolCall("propose_settings_change",
        Map.of("values", Map.of("street", "B"))), NOW, p -> {});
    Bot live = Bot.create(BOT, OWNER, "S", "p", NOW);
    live.setBusinessProfile(new BusinessProfile(null, null, "C", null, null, null, null, null), NOW);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot), Optional.of(live));
    service.settleWhatsapp(BOT, phone, "p", true, NOW);
    assertThat(proposals.rows.get("p").status()).isEqualTo(Status.FAILED);
    assertThat(live.businessProfile().street()).isEqualTo("C");
    verify(bots, never()).save(any());
    assertThat(recorded().detail()).contains("out of date");
  }

  @Test
  void databaseErrorsNeverReachLogsLedgerDetailsOrRepliesForAnyNewKind() {
    String secret = "PRIVATE INSTRUCTION IN A ROW";
    when(bots.save(any())).thenThrow(new IllegalStateException(secret));
    var logger = java.util.logging.Logger.getLogger(AssistantProposalService.class.getName());
    var records = new java.util.ArrayList<java.util.logging.LogRecord>();
    var capture = new java.util.logging.Handler() {
      @Override public void publish(java.util.logging.LogRecord record) { records.add(record); }
      @Override public void flush() {}
      @Override public void close() {}
    };
    logger.addHandler(capture);
    try {
      for (Kind kind : List.of(Kind.EDIT_INSTRUCTIONS, Kind.RESTORE_INSTRUCTIONS, Kind.CHANGE_SETTINGS)) {
        String id = kind.name();
        bot.setLanguage(kind == Kind.RESTORE_INSTRUCTIONS ? "es" : "en", NOW);
        pending(id, kind, kind.instructions()
            ? Map.of("baseHash", InstructionEdits.hash(bot.personality()), "result", secret + id)
            : Map.of("values", Map.of("name", "Updated"), "changes",
                List.of(Map.of("field", "name", "before", "S", "after", "Updated"))));
        assertThat(service.approve(OWNER, BOT, id, null).status()).isEqualTo(Status.FAILED);
      }
    } finally {
      logger.removeHandler(capture);
    }
    assertThat(records).hasSize(3).allSatisfy(r -> {
      assertThat(r.getThrown()).isNull();
      assertThat(r.getMessage()).contains("IllegalStateException").doesNotContain(secret);
    });
    ArgumentCaptor<OwnerActionRecord> ledger = ArgumentCaptor.captor();
    verify(actionLog, times(3)).append(ledger.capture());
    ArgumentCaptor<String> replies = ArgumentCaptor.captor();
    verify(messenger, times(3)).post(eq(bot), any(), replies.capture(), eq(NOW), eq(true));
    assertThat(replies.getAllValues()).containsExactly("I couldn't make the change. Please try again.",
        "No he podido hacer el cambio. Inténtalo de nuevo.", "I couldn't make the change. Please try again.");
    assertThat(ledger.getAllValues()).extracting(OwnerActionRecord::detail)
        .containsExactlyElementsOf(replies.getAllValues());
  }

  @Test
  void duplicateInstructionDraftStillReturnsTheOriginalPreviewId() {
    var call = new ToolCall("propose_instructions_edit", Map.of("append", " extra"));
    manager.stage(bot, whatsapp, call, NOW, p -> {});
    var again = new ManagerProposals(versions, flavor, new ProposalDrafts(proposals, () -> "other"));
    assertThat(again.stage(bot, whatsapp, call, NOW, p -> {})).contains("proposalId=p", "extra");
    assertThat(proposals.rows).containsOnlyKeys("p");
  }

  @Test void managerApprovesOnlyOnItsOwnLiveThreadEvenWithAnEmployeeLine() {
    var delivery = OwnerFixtures.manager(bot, conversations, bots,
        mock(com.expressai.application.port.out.WhatsappGateway.class), ids, clock, NOW);
    service = new AssistantProposalService(bots, proposals, entries, ownerActions, automations,
        new ProposalDecisions(proposals, actionLog, ids), conversations, messenger, ids,
        clock, settings, delivery.lines(), mock(DashboardTools.class));
    var thread = OwnerFixtures.managerThread(bot, ConversationId.of("manager"), NOW);
    when(conversations.findById(thread.id())).thenReturn(Optional.of(thread));
    proposals.insert(AssistantProposal.pending("p", BOT, thread.id(), Kind.SEND_EMAIL,
        Map.of("to", "a@x.test"), "mail", NOW));
    assertThat(service.settleWhatsapp(BOT, WhatsappJid.ofManager("34777"), "p", true, NOW)).isFalse();
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isFalse();
    assertThat(service.settleWhatsapp(BOT, thread.jid(), "p", true, NOW)).isTrue();
    verify(ownerActions).run(eq(bot), any());
  }

  @Test void samePhoneNewVerificationCannotAdmitOldApproval() {
    phoneProposal("p", Kind.SEND_EMAIL);
    bot.linkAdminPhone("34600111222", NOW.plusSeconds(5));
    assertThat(service.settleWhatsapp(BOT, phone, "p", true, NOW)).isFalse();
    assertThat(proposals.rows.get("p").status()).isEqualTo(Status.PENDING);
    verify(ownerActions, never()).run(any(), any());
  }
}
