package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.GetBotMetricsUseCase;
import com.expressai.application.port.in.ListBotAutomationsUseCase;
import com.expressai.application.port.in.OwnerTaskUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ClaimVerificationGateway;
import com.expressai.application.port.out.ClaimVerificationGateway.Outcome;
import com.expressai.application.port.out.ClaimVerificationGateway.Verdict;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailGateway;
import com.expressai.application.port.out.MailReaderGateway;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerAiGateway;
import com.expressai.application.port.out.OwnerAiGateway.Mode;
import com.expressai.application.port.out.OwnerAiGateway.Request;
import com.expressai.application.port.out.OwnerAiGateway.Result;
import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.application.port.out.OwnerConversationEventRepository;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.application.port.out.SmtpMailGateway;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.service.support.BotEmailSender;
import com.expressai.application.service.support.ClaimAnnotator;
import com.expressai.application.service.support.OwnerAgentToolkit;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerTask;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.OwnerTaskId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RunOwnerTaskServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-09T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final ConversationId CONV_ID = ConversationId.of("c-1");
  private static final OwnerTaskId TASK_ID = OwnerTaskId.of("t-1");

  @Mock private OwnerTaskRepository tasks;
  @Mock private com.expressai.application.port.out.ActivityRepository activity;
  @Mock private com.expressai.application.port.out.ReaderAiGateway readerAi;
  @Mock private OwnerAiGateway ai;
  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private WhatsappGateway whatsapp;
  @Mock private IdGenerator ids;
  @Mock private RateLimitCounter rateLimits;
  @Mock private Clock clock;

  // The toolkit is a concrete class Mockito cannot instrument on this JDK ("Byte Buddy could not
  // instrument all classes within the mock's type hierarchy", JDK 25 + Mockito 5.14), so it is
  // built for real over mocked collaborators — exactly as OwnerAgentServiceTest does. Tool
  // results are then steered through those collaborators instead of through the toolkit.
  @Mock private ListBotAutomationsUseCase automations;
  @Mock private GetBotMetricsUseCase metrics;
  @Mock private OwnerConversationEventRepository events;
  @Mock private OwnerActionLogRepository actionLog;
  @Mock private MailReaderGateway mailReader;
  @Mock private IntegrationRepository integrations;
  @Mock private MailGateway mail;
  @Mock private SmtpMailGateway smtpMail;
  @Mock private GoogleOAuthClient googleOAuthClient;
  @Mock private ClaimVerificationGateway claimVerifier;

  /** Runs submitted work inline so a test sees the whole task in one call. */
  private final Executor inline = Runnable::run;

  private RunOwnerTaskService service;
  private OwnerAgentToolkit toolkit;
  private ClaimAnnotator claimAnnotator;
  private Bot bot;
  private Conversation thread;
  private OwnerTask task;

  @BeforeEach
  void setUp() {
    lenient().when(clock.now()).thenReturn(NOW);
    toolkit = new OwnerAgentToolkit(automations, metrics, conversations, events,
        actionLog, mailReader,
        new BotEmailSender(integrations, mail, smtpMail, googleOAuthClient, clock), tasks, activity,
        new com.expressai.application.service.support.DelegatedReader(activity, conversations, readerAi),
        org.mockito.Mockito.mock(com.expressai.application.port.out.ApiKeyRepository.class));
    // Existing tests build Result with the 2-arg convenience constructor (citations() defaults
    // to empty), so annotate() short-circuits and claimVerifier is never invoked unstubbed.
    claimAnnotator = new ClaimAnnotator(claimVerifier);
    service = new RunOwnerTaskService(inline, tasks, ai, toolkit, claimAnnotator, bots,
        conversations, OwnerFixtures.delivery(conversations, whatsapp, ids), ids, rateLimits, clock, 5, 12, 480, 15);
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "Ana", "p", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber("PN_1", null, NOW.minusSeconds(86400));
    bot.linkAdminPhone("34600111222", NOW.minusSeconds(86400));
    thread = Conversation.start(CONV_ID, BOT_ID, WhatsappJid.of("34600111222@s.whatsapp.net"), NOW);
    thread.markOwnerAdmin();
    thread.appendUserMessage(MessageId.of("u-msg"), "búscame caterers", NOW.minusSeconds(60));
    task = OwnerTask.queue(TASK_ID, BOT_ID, CONV_ID, "find 15 caterers", NOW.minusSeconds(60));
    lenient().when(tasks.updateRunning(any())).thenReturn(true);
    lenient().when(tasks.cancelActive(any(), any())).thenAnswer(i -> {
      task.cancel(i.getArgument(1));
      return true;
    });
    org.mockito.Mockito.lenient().doAnswer(i -> {
      task.releaseDelivery();
      return null;
    }).when(tasks).releaseDelivery(any(), any());
    lenient().when(tasks.findById(TASK_ID)).thenReturn(Optional.of(task));
    lenient().when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    lenient().when(conversations.findById(CONV_ID)).thenReturn(Optional.of(thread));
    // What the real bot_context renderer reads; empty everywhere, the content is Task 3's test.
    lenient().when(automations.list(any())).thenReturn(List.of());
    lenient().when(events.findRecentByBot(any(), any(), anyInt())).thenReturn(List.of());
    lenient().when(actionLog.recentByConversation(any(), anyInt())).thenReturn(List.of());
    lenient().when(tasks.findRecentByConversation(any(), anyInt())).thenReturn(List.of());
    lenient().when(ids.newId()).thenReturn("m-1");
    lenient().when(whatsapp.sendText(anyString(), any(), anyString())).thenReturn("wamid-1");
    // The delivery claim is one conditional UPDATE; the fake stamps delivered_at on the shared
    // row exactly as the adapter's JPQL does, so the tests keep asserting on task.deliveredAt().
    lenient().when(tasks.claimForDelivery(any(), any())).thenAnswer(inv -> {
      task.markDelivered(inv.getArgument(1));
      return true;
    });
  }

  private void claimed() {
    when(tasks.claimForRun(TASK_ID, NOW)).thenAnswer(inv -> { task.start(NOW); return true; });
  }

  @Test
  void startQueuesSubmitsAndWordsTheResult() {
    when(tasks.findActiveByConversation(CONV_ID)).thenReturn(Optional.empty());
    when(rateLimits.incrementToday("owner-tasks", BOT_ID.value())).thenReturn(1L);
    org.mockito.Mockito.doAnswer(i -> {
      i.<Runnable>getArgument(0).run();
      return null;
    }).when(tasks).afterCommit(any());
    when(ids.newId()).thenReturn("t-new");
    when(tasks.claimForRun(OwnerTaskId.of("t-new"), NOW)).thenReturn(false); // stop the inline run

    String out = service.start(bot, thread, "  find 15 caterers ", NOW);

    assertThat(out).startsWith("Task queued: «find 15 caterers»");
    assertThat(out).contains("tell the owner you will write back");
    ArgumentCaptor<OwnerTask> saved = ArgumentCaptor.forClass(OwnerTask.class);
    verify(tasks).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(OwnerTask.Status.QUEUED);
    verify(tasks).claimForRun(OwnerTaskId.of("t-new"), NOW);
  }

  @Test
  void startRefusesWhileOneIsActiveAndOverTheDailyCap() {
    when(tasks.findActiveByConversation(CONV_ID)).thenReturn(Optional.of(task));
    assertThat(service.start(bot, thread, "another", NOW))
        .startsWith("Error: a task is already running: «find 15 caterers»");

    when(tasks.findActiveByConversation(CONV_ID)).thenReturn(Optional.empty());
    when(rateLimits.incrementToday("owner-tasks", BOT_ID.value())).thenReturn(6L);
    assertThat(service.start(bot, thread, "another", NOW)).startsWith("Error: daily limit");
    verify(tasks, never()).save(any());
  }

  @Test
  void startRefusesABlankGoal() {
    when(tasks.findActiveByConversation(CONV_ID)).thenReturn(Optional.empty());
    assertThat(service.start(bot, thread, "   ", NOW)).startsWith("Error: the goal is empty");
    verify(tasks, never()).save(any());
  }

  @Test
  void aTaskCannotStageActionsOrRunAnUnclassifiedTool() {
    claimed();
    when(ai.process(any()))
        .thenReturn(new Result("", List.of(
            new ToolCall("send_email", Map.of()), new ToolCall("configure_automation", Map.of()),
            new ToolCall("read_assistant_instructions", Map.of()),
            new ToolCall("preview_instructions", Map.of()),
            new ToolCall("propose_instructions_edit", Map.of()),
            new ToolCall("propose_instructions_restore", Map.of()),
            new ToolCall("propose_settings_change", Map.of()),
            new ToolCall("dashboard_actions", Map.of()), new ToolCall("dashboard_link", Map.of()),
            new ToolCall("dashboard_read", Map.of()), new ToolCall("dashboard_change",
                Map.of("action", "delete_assistant", "args", Map.of())),
            new ToolCall("delete_assistant", Map.of()))))
        .thenReturn(new Result("Sin cambios.", List.of()));
    service.run(TASK_ID);

    ArgumentCaptor<Request> requests = ArgumentCaptor.forClass(Request.class);
    verify(ai, org.mockito.Mockito.times(2)).process(requests.capture());
    assertThat(requests.getValue().outcomes()).hasSize(12)
        .allMatch(outcome -> outcome.result().startsWith("Error: action not available"));
    verify(actionLog, never()).append(any());
  }

  @Test
  void happyPathRunsToolRoundsThenDeliversTheReport() {
    claimed();
    when(ai.process(any()))
        .thenReturn(new Result("", List.of(new ToolCall("c1", "get_bot_overview", Map.of()))))
        .thenReturn(new Result("", List.of(new ToolCall("c2", "note_progress", Map.of("text", "half way")))))
        .thenReturn(new Result("Aquí tienes 15 caterers…", List.of()));

    service.run(TASK_ID);

    ArgumentCaptor<Request> reqs = ArgumentCaptor.forClass(Request.class);
    verify(ai, org.mockito.Mockito.times(3)).process(reqs.capture());
    assertThat(reqs.getAllValues().get(0).mode()).isEqualTo(Mode.TASK);
    assertThat(reqs.getAllValues().get(0).history()).isEmpty();
    assertThat(reqs.getAllValues().get(0).userMessage()).isEqualTo("find 15 caterers");
    assertThat(reqs.getAllValues().get(2).outcomes().get(0).result()).startsWith("Noted");
    assertThat(task.status()).isEqualTo(OwnerTask.Status.DONE);
    assertThat(task.rounds()).isEqualTo(3);
    assertThat(task.progress()).contains("half way");
    assertThat(task.report()).contains("Aquí tienes 15 caterers…");
    assertThat(task.deliveredAt()).contains(NOW);
    verify(whatsapp).sendText("PN_1", thread.jid(), "Aquí tienes 15 caterers…");
    verify(conversations).attachWabaMessageId(any(), eq("wamid-1"));
    assertThat(thread.messages()).extracting(m -> m.content()).contains("Aquí tienes 15 caterers…");
  }

  /** ClaimAnnotator wiring for the background-task path: nobody reads the intermediate rounds,
   *  so the report the owner actually gets on WhatsApp must carry the flag, not just the stored
   *  {@code task.report()} pre-annotation. */
  @Test
  void aClaimTheVerifierCannotConfirmIsFlaggedOnTheDeliveredReport() {
    claimed();
    OwnerAiGateway.Citation citation = new OwnerAiGateway.Citation(
        "Café Luna cierra los lunes.", "Abierto todos los días.", "https://example.com");
    when(ai.process(any())).thenReturn(new Result(
        "Café Luna cierra los lunes.", List.of(), false, false, null, List.of(citation)));
    when(claimVerifier.verify(List.of(citation))).thenReturn(List.of(
        new Verdict(citation, Outcome.CONTRADICTS, 0.9)));

    service.run(TASK_ID);

    assertThat(task.report().orElseThrow())
        .startsWith("Café Luna cierra los lunes.")
        .contains("No he podido confirmar en la fuente");
    verify(whatsapp).sendText(eq("PN_1"), eq(thread.jid()), org.mockito.ArgumentMatchers.contains(
        "No he podido confirmar en la fuente"));
  }

  @Test
  void budgetSpentForcesOneNoToolsRound() {
    claimed();
    // Clock: claim at NOW, then every later read is past the 480s budget.
    when(clock.now()).thenReturn(NOW, NOW, NOW.plusSeconds(500), NOW.plusSeconds(500),
        NOW.plusSeconds(500), NOW.plusSeconds(500), NOW.plusSeconds(500));
    when(ai.process(any()))
        .thenReturn(new Result("", List.of(new ToolCall("c1", "get_bot_overview", Map.of()))))
        .thenReturn(new Result("partial report", List.of()));

    service.run(TASK_ID);

    ArgumentCaptor<Request> reqs = ArgumentCaptor.forClass(Request.class);
    verify(ai, org.mockito.Mockito.times(2)).process(reqs.capture());
    assertThat(reqs.getAllValues().get(1).allowTools()).isFalse();
    assertThat(task.status()).isEqualTo(OwnerTask.Status.DONE);
  }

  @Test
  void truncatedReportFailsHonestly() {
    claimed();
    when(ai.process(any())).thenReturn(new Result("half…", List.of(), false, true, null));

    service.run(TASK_ID);

    assertThat(task.status()).isEqualTo(OwnerTask.Status.FAILED);
    // Substring, not OptionalAssert.contains (which demands the whole value): the reason is a
    // sentence the owner reads inside the failure message, it only has to name the cause.
    assertThat(task.error().orElseThrow()).contains("length limit");
    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("PN_1"), any(), text.capture());
    assertThat(text.getValue()).contains("find 15 caterers").doesNotContain("half…");
  }

  @Test
  void modelFailureFailsTheTaskAndTellsTheOwner() {
    claimed();
    when(ai.process(any())).thenThrow(new RuntimeException("read timeout"));

    service.run(TASK_ID);

    assertThat(task.status()).isEqualTo(OwnerTask.Status.FAILED);
    verify(whatsapp).sendText(eq("PN_1"), any(), anyString());
    assertThat(task.deliveredAt()).isPresent();
  }

  @Test
  void cancelBetweenRoundsStopsWithoutAMessage() {
    claimed();
    when(ai.process(any()))
        .thenReturn(new Result("", List.of(new ToolCall("c1", "get_bot_metrics", Map.of()))))
        .thenAnswer(inv -> { throw new AssertionError("must not run a round after cancel"); });
    // get_bot_metrics is the one read tool bot_context does not itself call, so this answer
    // fires exactly once, inside the tool: the owner cancelled while the tool ran.
    when(metrics.forOwner(any())).thenAnswer(inv -> {
      task.cancel(NOW);
      return List.of();
    });

    service.run(TASK_ID);

    assertThat(task.status()).isEqualTo(OwnerTask.Status.CANCELLED);
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
  }

  @Test
  void reportIsHeldOutsideTheServiceWindowAndFlushedLater() {
    claimed();
    Conversation quiet = Conversation.start(CONV_ID, BOT_ID, thread.jid(), NOW.minusSeconds(200000));
    quiet.markOwnerAdmin();
    quiet.appendUserMessage(MessageId.of("old"), "hola", NOW.minusSeconds(100000)); // > 24h ago
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(quiet));
    when(ai.process(any())).thenReturn(new Result("late report", List.of()));

    service.run(TASK_ID);

    assertThat(task.status()).isEqualTo(OwnerTask.Status.DONE);
    assertThat(task.deliveredAt()).isEmpty();
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());

    when(tasks.findUndeliveredByConversation(CONV_ID)).thenReturn(List.of(task));
    int sent = service.flushHeldReports(bot, quiet, NOW.plusSeconds(3600));
    assertThat(sent).isEqualTo(1);
    verify(whatsapp).sendText("PN_1", quiet.jid(), "late report");
    assertThat(task.deliveredAt()).contains(NOW.plusSeconds(3600));
  }

  @Test
  void unclaimedTaskDoesNotRun() {
    when(tasks.claimForRun(TASK_ID, NOW)).thenReturn(false);
    service.run(TASK_ID);
    verify(ai, never()).process(any());
  }

  @Test
  void cancelUseCaseCancelsTheActiveTask() {
    when(tasks.findActiveByConversation(CONV_ID)).thenReturn(Optional.of(task));
    assertThat(service.cancel(thread, NOW)).isEqualTo("Cancelled: «find 15 caterers»");
    assertThat(task.status()).isEqualTo(OwnerTask.Status.CANCELLED);
    verify(tasks).cancelActive(TASK_ID, NOW);

    when(tasks.findActiveByConversation(CONV_ID)).thenReturn(Optional.empty());
    assertThat(service.cancel(thread, NOW)).startsWith("Nothing to cancel");
  }

  @Test
  void aLostDeliveryClaimSendsNothingAndWritesNoBubble() {
    claimed();
    when(ai.process(any())).thenReturn(new Result("the report", List.of()));
    // doReturn form: when(...) would invoke the setUp answer, which stamps the row.
    org.mockito.Mockito.doReturn(false).when(tasks).claimForDelivery(any(), any());

    service.run(TASK_ID);

    assertThat(task.status()).isEqualTo(OwnerTask.Status.DONE);
    assertThat(task.deliveredAt()).isEmpty();
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
    assertThat(thread.messages()).extracting(m -> m.content()).doesNotContain("the report");
  }

  @Test
  void aFailedSendWritesNoBubbleAndReleasesTheClaim() {
    claimed();
    when(ai.process(any())).thenReturn(new Result("the report", List.of()));
    when(whatsapp.sendText(anyString(), any(), anyString()))
        .thenThrow(new RuntimeException("whatsapp 500"));

    service.run(TASK_ID);

    assertThat(task.status()).isEqualTo(OwnerTask.Status.DONE);
    assertThat(task.deliveredAt()).as("released, so the next flush offers it again").isEmpty();
    assertThat(thread.messages()).extracting(m -> m.content()).doesNotContain("the report");
    verify(conversations, never()).attachWabaMessageId(any(), anyString());
  }

  @Test
  void aBlankReplyFailsInsteadOfDeliveringAnEmptyReport() {
    claimed();
    when(ai.process(any())).thenReturn(new Result("   ", List.of()));

    service.run(TASK_ID);

    assertThat(task.status()).isEqualTo(OwnerTask.Status.FAILED);
    assertThat(task.error().orElseThrow()).contains("empty report");
    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("PN_1"), any(), text.capture());
    assertThat(text.getValue()).contains("find 15 caterers");
  }

  @Test
  void aReadOnlyRoundSavesNothingAndAMemoryRoundSavesTheFreshlyReadThread() {
    claimed();
    Conversation reloaded =
        Conversation.start(CONV_ID, BOT_ID, thread.jid(), NOW.minusSeconds(300));
    reloaded.markOwnerAdmin();
    reloaded.appendUserMessage(MessageId.of("u-2"), "y esto", NOW.minusSeconds(30));
    // The live row: the owner's /reset (or a Memory-panel edit) replaces it mid-round, which is
    // exactly the write an unconditional save of the round's own instance used to revert.
    AtomicReference<Conversation> live = new AtomicReference<>(thread);
    when(conversations.findById(CONV_ID)).thenAnswer(inv -> Optional.of(live.get()));
    when(metrics.forOwner(any())).thenAnswer(inv -> {
      live.set(reloaded);
      return List.of();
    });
    when(ai.process(any()))
        // Round 0: read-only. Nothing may be written back.
        .thenReturn(new Result("", List.of(new ToolCall("c1", "get_bot_overview", Map.of()))))
        // Round 1: the row is replaced by the first tool, the second writes a fact.
        .thenReturn(new Result("", List.of(
            new ToolCall("c2", "get_bot_metrics", Map.of()),
            new ToolCall("c3", "remember_owner_fact", Map.of("facts",
                List.of(Map.of("key", "proveedor", "value", "Catering Sol")))))))
        .thenReturn(new Result("the report", List.of()));

    service.run(TASK_ID);

    ArgumentCaptor<Conversation> saved = ArgumentCaptor.forClass(Conversation.class);
    // Exactly two: the memory round and the report bubble. The read-only round wrote nothing.
    verify(conversations, org.mockito.Mockito.times(2)).saveOwnerPost(saved.capture());
    assertThat(saved.getAllValues()).allSatisfy(c -> assertThat(c).isSameAs(reloaded));
    assertThat(reloaded.customerMemory().orElseThrow().promptSection()).contains("Catering Sol");
    assertThat(reloaded.messages()).extracting(m -> m.content()).contains("the report");
    assertThat(thread.messages()).extracting(m -> m.content()).doesNotContain("the report");
  }

  @Test
  void anOverLongReportIsCutAtTheWhatsappLimitButStoredWhole() {
    claimed();
    String huge = "x".repeat(6000);
    when(ai.process(any())).thenReturn(new Result(huge, List.of()));

    service.run(TASK_ID);

    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("PN_1"), any(), text.capture());
    String sent = text.getValue();
    assertThat(sent.codePointCount(0, sent.length()))
        .isLessThanOrEqualTo(RunOwnerTaskService.MAX_REPORT_CHARS);
    assertThat(sent).endsWith(RunOwnerTaskService.CUT_NOTICE_ES);
    assertThat(task.report().orElseThrow()).as("the stored report stays complete").isEqualTo(huge);
    assertThat(thread.messages()).extracting(m -> m.content()).contains(sent);
  }

  @Test
  void aRejectedSubmitLeavesTheRowQueuedForTheNextTick() {
    Executor rejecting = r -> {
      throw new RejectedExecutionException("queue full");
    };
    RunOwnerTaskService full = new RunOwnerTaskService(rejecting, tasks, ai, toolkit,
        claimAnnotator, bots, conversations, OwnerFixtures.delivery(conversations, whatsapp, ids), ids, rateLimits, clock, 5, 12, 480, 15);
    when(tasks.findQueuedBefore(NOW.minusSeconds(60), 20)).thenReturn(List.of(task));
    when(tasks.findRunningStaleBefore(NOW.minusSeconds(900), 20)).thenReturn(List.of());

    OwnerTaskUseCase.Tick tick = full.resubmitAndSweep(NOW);

    assertThat(tick.resubmitted()).isEqualTo(1);
    assertThat(tick.swept()).isZero();
    assertThat(task.status()).isEqualTo(OwnerTask.Status.QUEUED);
    verify(tasks, never()).save(any());
    verify(tasks, never()).claimForRun(any(), any());
    verify(ai, never()).process(any());
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
  }

  @Test
  void aResubmittedRowAlreadyTakenElsewhereRunsNothing() {
    when(tasks.findQueuedBefore(NOW.minusSeconds(60), 20)).thenReturn(List.of(task));
    when(tasks.findRunningStaleBefore(NOW.minusSeconds(900), 20)).thenReturn(List.of());
    when(tasks.claimForRun(TASK_ID, NOW)).thenReturn(false);

    OwnerTaskUseCase.Tick tick = service.resubmitAndSweep(NOW);

    assertThat(tick.resubmitted()).isEqualTo(1);
    verify(ai, never()).process(any());
    verify(tasks, never()).save(any());
    verify(whatsapp, never()).sendText(anyString(), any(), anyString());
  }

  @Test
  void sweepFailsStaleRunningRowsAndTellsTheOwner() {
    task.start(NOW.minusSeconds(2000));
    when(tasks.findQueuedBefore(NOW.minusSeconds(60), 20)).thenReturn(List.of());
    when(tasks.findRunningStaleBefore(NOW.minusSeconds(900), 20)).thenReturn(List.of(task));

    OwnerTaskUseCase.Tick tick = service.resubmitAndSweep(NOW);

    assertThat(tick.swept()).isEqualTo(1);
    assertThat(task.status()).isEqualTo(OwnerTask.Status.FAILED);
    assertThat(task.error().orElseThrow()).contains("restart");
    verify(whatsapp).sendText(eq("PN_1"), any(), anyString());
  }

  @Test
  void aReportReachesTheDashboardThreadOfABotWithNoNumber() {
    Bot numberless = Bot.create(BOT_ID, UserId.of("u-1"), "Ana", "p", NOW.minusSeconds(86400));
    Conversation dashboard = Conversation.startDashboard(
        CONV_ID, BOT_ID, WhatsappJid.ofDashboard(BOT_ID.value()), NOW.minusSeconds(172800));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(numberless));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(dashboard));
    claimed();
    when(ai.process(any())).thenReturn(new OwnerAiGateway.Result("Found three.", List.of()));

    service.run(TASK_ID);

    assertThat(dashboard.messages()).extracting(m -> m.content()).containsExactly("Found three.");
    assertThat(task.deliveredAt()).isPresent();
    org.mockito.Mockito.verifyNoInteractions(whatsapp);
  }

  @Test void heldReportCanReachManagerWithNoAssistantNumber() {
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "Ana", "p", NOW);
    var delivery = OwnerFixtures.manager(bot, conversations, bots, whatsapp, ids, clock, NOW);
    service = new RunOwnerTaskService(inline, tasks, ai, toolkit, claimAnnotator, bots,
        conversations, delivery, ids, rateLimits, clock, 5, 12, 480, 15);
    thread = OwnerFixtures.managerThread(bot, CONV_ID, NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(thread));
    task.start(NOW);
    task.complete("report", NOW);
    when(tasks.findUndeliveredByConversation(CONV_ID)).thenReturn(List.of(task));
    assertThat(service.flushHeldReports(bot, thread, NOW)).isOne();
    verify(whatsapp).sendText("manager", OwnerFixtures.OWNER, "*Ana*\nreport");
    assertThat(thread.messages().get(0).content()).isEqualTo("report");
  }

  @Test void secondChunkFailureResumesAtFirstUnsentCharacter() {
    var delivery = OwnerFixtures.manager(bot, conversations, bots, whatsapp, ids, clock, NOW);
    service = new RunOwnerTaskService(inline, tasks, ai, toolkit, claimAnnotator, bots,
        conversations, delivery, ids, rateLimits, clock, 5, 12, 480, 15);
    thread = OwnerFixtures.managerThread(bot, CONV_ID, NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(thread));
    task.start(NOW);
    task.complete("x".repeat(4090) + "tail", NOW);
    when(tasks.findUndeliveredByConversation(CONV_ID)).thenReturn(List.of(task));
    when(whatsapp.sendText(any(), any(), any())).thenReturn("first")
        .thenThrow(new IllegalStateException()).thenReturn("second");
    var offset = new java.util.concurrent.atomic.AtomicInteger();
    when(tasks.reportOffset(TASK_ID)).thenAnswer(i -> offset.get());
    org.mockito.Mockito.doAnswer(i -> {
      offset.set(i.getArgument(1));
      return null;
    }).when(tasks).advanceReport(eq(TASK_ID), org.mockito.ArgumentMatchers.anyInt());
    assertThat(service.flushHeldReports(bot, thread, NOW)).isZero();
    assertThat(offset.get()).isEqualTo(4090);
    assertThat(service.flushHeldReports(bot, thread, NOW)).isOne();
    verify(whatsapp).sendText("manager", OwnerFixtures.OWNER, "*Ana*\n" + "x".repeat(4090));
    verify(whatsapp, org.mockito.Mockito.times(2)).sendText("manager", OwnerFixtures.OWNER,
        "*Ana*\ntail");
  }

  @Test void reportReloadsEmployeeAfterModelReturns() {
    String employee = "34600111222";
    bot.linkAdminPhone(employee, NOW);
    var fresh = Bot.create(BOT_ID, bot.ownerId(), "Ana", "p", NOW);
    fresh.attachWhatsappPhoneNumber("PN_1", null, NOW);
    var delivery = OwnerFixtures.manager(bot, conversations, bots, whatsapp, ids, clock, NOW);
    service = new RunOwnerTaskService(inline, tasks, ai, toolkit, claimAnnotator, bots,
        conversations, delivery, ids, rateLimits, clock, 5, 12, 480, 15);
    var source = OwnerFixtures.managerThread(bot, CONV_ID, NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(source));
    lenient().when(conversations.findByBotIdAndJid(BOT_ID, thread.jid())).thenReturn(Optional.of(thread));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot), Optional.of(fresh));
    claimed();
    when(ai.process(any())).thenReturn(new Result("report", List.of()));
    service.run(TASK_ID);
    verify(whatsapp, never()).sendText(eq("PN_1"), any(), any());
    verify(whatsapp).sendText(eq("manager"), eq(OwnerFixtures.OWNER), any());
  }

  @Test void acceptedChunkIsNeverReleasedOnProgressFailure() {
    var delivery = OwnerFixtures.manager(bot, conversations, bots, whatsapp, ids, clock, NOW);
    service = new RunOwnerTaskService(inline, tasks, ai, toolkit, claimAnnotator, bots,
        conversations, delivery, ids, rateLimits, clock, 5, 12, 480, 15);
    thread = OwnerFixtures.managerThread(bot, CONV_ID, NOW);
    task.start(NOW);
    task.complete("report", NOW);
    when(tasks.findUndeliveredByConversation(CONV_ID)).thenAnswer(i ->
        task.deliveredAt().isEmpty() ? List.of(task) : List.of());
    org.mockito.Mockito.doThrow(new IllegalStateException()).when(tasks).advanceReport(TASK_ID, 6);
    assertThat(service.flushHeldReports(bot, thread, NOW)).isZero();
    assertThat(service.flushHeldReports(bot, thread, NOW)).isZero();
    verify(tasks, never()).releaseDelivery(any(), any());
    verify(whatsapp).sendText(eq("manager"), any(), any());
  }
}
