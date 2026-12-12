package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.GetBotMetricsUseCase;
import com.expressai.application.port.in.ListBotAutomationsUseCase;
import com.expressai.application.port.out.ActivityRepository;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerAiGateway;
import com.expressai.application.port.out.OwnerAssistantNotifier;
import com.expressai.application.port.out.OwnerConversationEventRepository;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.SupervisorRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.service.support.OwnerAgentToolkit;
import com.expressai.application.service.support.OwnerThreads;
import com.expressai.application.service.support.WakeToolDispatcher;
import com.expressai.application.spend.SpendGuard;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.ActivityChannel;
import com.expressai.domain.enums.ActivityKind;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SupervisorServiceTest {

  /** 06:00 UTC is 07:00 in Madrid: before the brief. */
  private static final Instant START = Instant.parse("2026-12-08T06:00:00Z");
  private static final BotId BOT = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final String APP = "https://app.example";

  private final BotRepository bots = mock(BotRepository.class);
  private final ConversationRepository conversations = mock(ConversationRepository.class);
  private final ActivityRepository activity = mock(ActivityRepository.class);
  private final AssistantProposalRepository proposals = mock(AssistantProposalRepository.class);
  private final UserRepository users = mock(UserRepository.class);
  private final OwnerThreadMessenger messenger = mock(OwnerThreadMessenger.class);
  private final OwnerAssistantNotifier notifier = mock(OwnerAssistantNotifier.class);
  private final OwnerAiGateway ai = mock(OwnerAiGateway.class);
  private final WakeToolDispatcher dispatcher = mock(WakeToolDispatcher.class);
  private final OwnerConversationEventRepository digestRows =
      mock(OwnerConversationEventRepository.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final MovingClock clock = new MovingClock();
  private final FakeSupervision supervision = new FakeSupervision();
  private final List<ActivityRepository.Event> handoffs = new ArrayList<>();
  private final Bot bot = Bot.create(BOT, OWNER, "Shop", "p", START);
  private final Conversation ownerThread = Conversation.startDashboard(
      ConversationId.of("c_dash"), BOT, WhatsappJid.ofDashboard("b_1"), START);
  private double usedFraction;
  /** The allowance is used up but the account has its own Anthropic key: usedFraction reads 0. */
  private boolean allowanceUsedWithOwnKey;
  private SupervisorService service;
  private int sequence;

  @BeforeEach
  void setUp() {
    bot.setLanguage("en", START);
    service = service(true);
    when(bots.findById(BOT)).thenReturn(Optional.of(bot));
    when(ids.newId()).thenAnswer(i -> "id_" + sequence++);
    when(conversations.findByBotIdAndJid(BOT, ownerThread.jid()))
        .thenReturn(Optional.of(ownerThread));
    Conversation marta = Conversation.start(ConversationId.of("c_1"), BOT,
        WhatsappJid.of("34600000001@s.whatsapp.net"), START);
    marta.updateContactName("Marta", START);
    when(conversations.findById(marta.id())).thenReturn(Optional.of(marta));
    when(activity.events(eq(BOT), eq(ActivityKind.HANDOFF), any(), any())).thenAnswer(i -> {
      Instant after = i.getArgument(2);
      Instant upTo = i.getArgument(3);
      return handoffs.stream()
          .filter(e -> e.at().isAfter(after) && !e.at().isAfter(upTo))
          .toList();
    });
    User user = User.newSignup(OWNER, Email.of("login@example.com"), START);
    when(users.findById(OWNER)).thenReturn(Optional.of(user));
    answers("Marta asked for a person.");
  }

  private SupervisorService service(boolean enabled) {
    OwnerAgentToolkit toolkit = new OwnerAgentToolkit(mock(ListBotAutomationsUseCase.class),
        mock(GetBotMetricsUseCase.class), conversations, digestRows,
        mock(OwnerActionLogRepository.class),
        mock(com.expressai.application.port.out.MailReaderGateway.class),
        new com.expressai.application.service.support.BotEmailSender(
            mock(com.expressai.application.port.out.IntegrationRepository.class),
            mock(com.expressai.application.port.out.MailGateway.class),
            mock(com.expressai.application.port.out.SmtpMailGateway.class),
            mock(com.expressai.application.port.out.GoogleOAuthClient.class), clock),
        mock(com.expressai.application.port.out.OwnerTaskRepository.class), activity,
        new com.expressai.application.service.support.DelegatedReader(activity, conversations,
            mock(com.expressai.application.port.out.ReaderAiGateway.class)),
        mock(com.expressai.application.port.out.ApiKeyRepository.class));
    SupervisorService built = new SupervisorService(bots, conversations, activity, supervision,
        proposals, users, new OwnerThreads(conversations, ids, clock), messenger, notifier,
        new SupervisorTurn(ai, toolkit, dispatcher, clock), ids, clock, Runnable::run, enabled,
        APP);
    built.setSpendGuard(new SpendGuard() {
      @Override
      public boolean platformCapReached(String botId) {
        return usedFraction >= 1 || allowanceUsedWithOwnKey;
      }

      @Override
      public double usedFraction(String botId) {
        return usedFraction;
      }
    });
    return built;
  }

  private void answers(String reply) {
    when(ai.process(any())).thenReturn(new OwnerAiGateway.Result(reply, List.of()));
  }

  private void handoff(String conversationId) {
    handoffs.add(new ActivityRepository.Event(
        ConversationId.of(conversationId), ActivityChannel.WHATSAPP, clock.now));
  }

  private void tickAfter(Duration wait) {
    clock.now = clock.now.plus(wait);
    service.tick();
  }

  private List<String> posts() {
    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(messenger, org.mockito.Mockito.atLeast(0))
        .post(eq(bot), any(), text.capture(), any(), eq(true));
    return text.getAllValues();
  }

  @Test
  void threeHandoffsInTwoMinutesAreOneWakeThatPostsToTheOwnerThread() {
    handoff("c_1");
    tickAfter(Duration.ofMinutes(1));
    handoff("c_2");
    tickAfter(Duration.ofMinutes(1));
    handoff("c_3");
    tickAfter(Duration.ofMinutes(1));
    verifyNoInteractions(ai);

    tickAfter(Duration.ofMinutes(5));

    ArgumentCaptor<OwnerAiGateway.Request> request =
        ArgumentCaptor.forClass(OwnerAiGateway.Request.class);
    verify(ai, times(1)).process(request.capture());
    assertThat(request.getValue().mode()).isEqualTo(OwnerAiGateway.Mode.WAKE);
    assertThat(request.getValue().history()).isEmpty();
    assertThat(request.getValue().userMessage()).contains("[c_1]", "[c_2]", "[c_3]", "Marta");
    assertThat(supervision.wakes.values()).extracting(w -> w.status())
        .containsExactly(SupervisorRepository.WakeStatus.DONE);
    verify(messenger).post(eq(bot), eq(ownerThread), eq("Marta asked for a person."), any(),
        eq(true));
    // The WhatsApp digest keeps its own rows: the supervisor only ever reads them.
    verify(digestRows, never()).save(any());
  }

  @Test
  void theLeversAreScopedToTheWakesOwnConversationsAndTheSentinelPostsNothing() {
    when(ai.process(any()))
        .thenReturn(new OwnerAiGateway.Result("", List.of(new OwnerAiGateway.ToolCall(
            "pause_conversation", Map.of("conversation_id", "c_9", "reason", "r")))))
        .thenReturn(new OwnerAiGateway.Result("NOTHING_TO_REPORT", List.of()));
    when(dispatcher.dispatchInWake(any(), any(), any(), any(), any(), any())).thenReturn("Error: no");
    handoff("c_1");
    tickAfter(Duration.ofMinutes(1));

    tickAfter(Duration.ofMinutes(5));

    verify(dispatcher).dispatchInWake(eq(bot), eq(ownerThread), any(), any(), any(),
        eq(Set.of(ConversationId.of("c_1"))));
    assertThat(posts()).isEmpty();
  }

  @Test
  void aWakeIsClaimedOnce() {
    handoff("c_1");
    tickAfter(Duration.ofMinutes(1));
    String wakeId = supervision.wakes.keySet().iterator().next();

    service.runWake(wakeId);
    service.runWake(wakeId);

    verify(ai, times(1)).process(any());
  }

  @Test
  void theThirteenthWakeOfTheDayIsSkippedButTheHandoffStillReachesTheThread() {
    for (int i = 0; i < 12; i++) {
      supervision.insertWake(new SupervisorRepository.Wake("old_" + i, BOT,
          SupervisorRepository.WakeStatus.DONE, List.of(), LocalDate.parse("2026-12-08"),
          START, START));
    }
    handoff("c_1");
    tickAfter(Duration.ofMinutes(1));

    tickAfter(Duration.ofMinutes(5));

    verifyNoInteractions(ai);
    assertThat(supervision.skipped).containsExactly("daily_budget");
    assertThat(posts()).singleElement().asString().contains("Marta", "asked for a person");
  }

  @Test
  void atHalfTheCapNoModelRunsButTheUrgentEmailStillGoes() {
    usedFraction = 0.5;
    handoff("c_1");
    tickAfter(Duration.ofMinutes(1));
    tickAfter(Duration.ofMinutes(5));

    verifyNoInteractions(ai);
    assertThat(supervision.skipped).containsExactly("spend_half");
    verify(notifier).send(eq("login@example.com"), anyString(),
        org.mockito.ArgumentMatchers.contains(APP + "/dashboard/bots/b_1/conversations?c=c_1"));
  }

  @Test
  void anAccountWithItsOwnAnthropicKeyKeepsWakingPastTheAllowance() {
    allowanceUsedWithOwnKey = true;
    handoff("c_1");
    tickAfter(Duration.ofMinutes(1));
    answers("Marta wants a person.");

    tickAfter(Duration.ofMinutes(5));

    verify(ai, times(1)).process(any());
    assertThat(supervision.skipped).isEmpty();
  }

  @Test
  void withTheFlagOffNothingHappens() {
    service = service(false);
    handoff("c_1");

    tickAfter(Duration.ofMinutes(10));

    verifyNoInteractions(ai, notifier, messenger, activity);
    assertThat(supervision.wakes).isEmpty();
  }

  @Test
  void urgentEmailsAreSpacedFifteenMinutesApartAndCarryWhatPiledUp() {
    bot.setNotificationEmail(Email.of("alerts@example.com"), START);
    handoff("c_1");
    tickAfter(Duration.ofMinutes(1));
    handoff("c_2");
    tickAfter(Duration.ofMinutes(1));
    handoff("c_3");
    tickAfter(Duration.ofMinutes(1));
    verify(notifier, times(1)).send(anyString(), anyString(), anyString());

    tickAfter(Duration.ofMinutes(14));

    ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
    verify(notifier, times(2)).send(eq("alerts@example.com"), anyString(), body.capture());
    assertThat(body.getValue()).contains("c=c_2", "c=c_3").doesNotContain("c=c_1");
  }

  @Test
  void withUrgentEmailsOffNoneIsSentAndTheWakeStillReports() {
    bot.chooseSupervisorEmails(true, false, START);
    handoff("c_1");
    tickAfter(Duration.ofMinutes(1));
    tickAfter(Duration.ofMinutes(5));

    verifyNoInteractions(notifier);
    assertThat(posts()).containsExactly("Marta asked for a person.");
  }

  @Test
  void aRunThatNeverFinishedIsFailedAndItsHandoffReported() {
    supervision.insertWake(new SupervisorRepository.Wake("stuck", BOT,
        SupervisorRepository.WakeStatus.RUNNING,
        List.of(new SupervisorRepository.WakeEvent(
            ActivityKind.HANDOFF, "c_1", ActivityChannel.WHATSAPP, START)),
        LocalDate.parse("2026-12-08"), START, START));

    tickAfter(Duration.ofMinutes(16));

    assertThat(supervision.wakes.get("stuck").status())
        .isEqualTo(SupervisorRepository.WakeStatus.FAILED);
    assertThat(posts()).singleElement().asString().contains("Marta");
  }

  private void yesterdayHadActivity(LocalDate day) {
    when(activity.counts(eq(BOT), any(), eq(day), eq(day), any(), any(), any())).thenReturn(List.of(
        new ActivityRepository.Count(
            ActivityKind.CUSTOMER_MESSAGE, ActivityChannel.WHATSAPP, null, 41),
        new ActivityRepository.Count(
            ActivityKind.ASSISTANT_REPLY, ActivityChannel.WHATSAPP, null, 40),
        new ActivityRepository.Count(
            ActivityKind.ASSISTANT_REPLY, ActivityChannel.INSTAGRAM, null, 6),
        new ActivityRepository.Count(ActivityKind.HANDOFF, ActivityChannel.WHATSAPP, null, 1)));
  }

  @Test
  void theBriefGoesOutOnceAfterEightWithTheNumbersEvenAcrossRestarts() {
    yesterdayHadActivity(LocalDate.parse("2026-12-07"));
    answers("Nobody knew about parking.");
    tickAfter(Duration.ofMinutes(30));
    assertThat(posts()).isEmpty();

    tickAfter(Duration.ofMinutes(31));
    service = service(true);
    tickAfter(Duration.ofMinutes(1));

    assertThat(posts()).singleElement().asString()
        .contains("2026-12-07", "41 customer messages · 40 replies", "Instagram", "Handoffs: 1",
            "Nobody knew about parking.");
    verify(notifier, times(1)).send(eq("login@example.com"), anyString(), anyString());
    verify(ai, times(1)).process(any());
    assertThat(supervision.wakes.values()).extracting(w -> w.status())
        .containsExactly(SupervisorRepository.WakeStatus.DONE);
  }

  @Test
  void aQuietDayGetsNoBriefAndNoEmail() {
    tickAfter(Duration.ofHours(2));

    assertThat(posts()).isEmpty();
    verifyNoInteractions(notifier, ai);
  }

  @Test
  void aboveHalfTheCapTheBriefIsCountsOnly() {
    usedFraction = 0.6;
    yesterdayHadActivity(LocalDate.parse("2026-12-07"));

    tickAfter(Duration.ofHours(2));

    verifyNoInteractions(ai);
    assertThat(posts()).singleElement().asString().contains("40 replies");
    verify(notifier).send(eq("login@example.com"), anyString(), anyString());
  }

  @Test
  void eightOClockIsTheBusinessZonesNotMadrids() {
    // 06:00 UTC is already 15:00 on the 8th in Tokyo.
    bot.setTimezone("Asia/Tokyo", START);
    bot.chooseSupervisorEmails(false, true, START);
    yesterdayHadActivity(LocalDate.parse("2026-12-07"));

    tickAfter(Duration.ZERO);

    assertThat(posts()).hasSize(1);
    verifyNoInteractions(notifier);
  }

  private static final class MovingClock implements Clock {
    private Instant now = START;

    @Override
    public Instant now() {
      return now;
    }
  }

  /** In memory, with the same compare-and-set rules as the table. */
  private static final class FakeSupervision implements SupervisorRepository {
    private final Map<String, Wake> wakes = new LinkedHashMap<>();
    private final Map<String, Instant> claimedAt = new LinkedHashMap<>();
    private final List<String> skipped = new ArrayList<>();
    private final Set<String> briefs = new HashSet<>();
    private State state;

    @Override
    public List<BotId> botsWithActivitySince(Instant since) {
      return List.of(BOT);
    }

    @Override
    public Optional<State> findState(BotId botId) {
      return Optional.ofNullable(state);
    }

    @Override
    public void saveState(State saved) {
      state = saved;
    }

    @Override
    public Optional<Wake> findWake(String id) {
      return Optional.ofNullable(wakes.get(id));
    }

    @Override
    public Optional<Wake> findCollecting(BotId botId) {
      return wakes.values().stream().filter(w -> w.status() == WakeStatus.COLLECTING).findFirst();
    }

    @Override
    public void insertWake(Wake wake) {
      wakes.put(wake.id(), wake);
      claimedAt.put(wake.id(), wake.firstEventAt());
    }

    @Override
    public void updateEvents(String id, List<WakeEvent> events) {
      Wake w = wakes.get(id);
      wakes.put(id, new Wake(id, w.botId(), w.status(), events, w.localDate(), w.firstEventAt(),
          w.dueAt()));
    }

    @Override
    public List<Wake> findDue(Instant now) {
      return wakes.values().stream()
          .filter(w -> w.status() == WakeStatus.COLLECTING && !w.dueAt().isAfter(now))
          .toList();
    }

    private boolean move(String id, WakeStatus from, WakeStatus to) {
      Wake w = wakes.get(id);
      if (w.status() != from) {
        return false;
      }
      wakes.put(id, new Wake(id, w.botId(), to, w.events(), w.localDate(), w.firstEventAt(),
          w.dueAt()));
      return true;
    }

    @Override
    public boolean claim(String id, Instant now, LocalDate localDate) {
      claimedAt.put(id, now);
      return move(id, WakeStatus.COLLECTING, WakeStatus.RUNNING);
    }

    @Override
    public boolean skip(String id, String reason, Instant now) {
      skipped.add(reason);
      return move(id, WakeStatus.COLLECTING, WakeStatus.SKIPPED);
    }

    @Override
    public boolean finish(String id, WakeStatus status, Instant now) {
      return move(id, WakeStatus.RUNNING, status);
    }

    @Override
    public int countRuns(BotId botId, LocalDate localDate) {
      return (int) wakes.values().stream()
          .filter(w -> w.localDate().equals(localDate))
          .filter(w -> w.status() == WakeStatus.RUNNING || w.status() == WakeStatus.DONE
              || w.status() == WakeStatus.FAILED)
          .count();
    }

    @Override
    public List<Wake> findRunningClaimedBefore(Instant cutoff) {
      return wakes.values().stream()
          .filter(w -> w.status() == WakeStatus.RUNNING && claimedAt.get(w.id()).isBefore(cutoff))
          .toList();
    }

    @Override
    public boolean claimBrief(BotId botId, LocalDate localDate, Instant now) {
      return briefs.add(botId.value() + localDate);
    }

    @Override
    public void releaseBrief(BotId botId, LocalDate localDate) {
      briefs.remove(botId.value() + localDate);
    }
  }
}
