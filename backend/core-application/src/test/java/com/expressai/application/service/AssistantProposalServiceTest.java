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
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotKnowledgeEntryRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.AssistantProposal.Kind;
import com.expressai.domain.entity.AssistantProposal.Status;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.AssistantNotFoundException;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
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

  @BeforeEach
  void setUp() {
    service = new AssistantProposalService(bots, proposals, entries, ownerActions, automations,
        actionLog, conversations, messenger, ids, clock);
    when(bots.findById(BOT)).thenReturn(Optional.of(Bot.create(BOT, OWNER, "S", "p", NOW)));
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
  void approvingACalendarChangeRunsItThroughTheSameCodeAsAYes() {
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

  /** In memory, so the compare-and-set behaves like the real one. */
  private static final class FakeProposals implements AssistantProposalRepository {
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
      return rows.values().stream().filter(p -> p.status() == Status.PENDING).toList();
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
}
