package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.AiTurnRunner;
import com.expressai.application.port.in.RunPendingAiTurnUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.PendingAiTurnRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.PendingAiTurn;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RunPendingAiTurnServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-22T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final ConversationId CONV_ID = ConversationId.of("c-1");
  private static final WhatsappJid JID = WhatsappJid.of("34600000094@s.whatsapp.net");

  @Mock private PendingAiTurnRepository pending;
  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private AiTurnRunner turns;
  @Mock private Clock clock;

  private RunPendingAiTurnService service;

  // Must be >= RunPendingAiTurnService.TICK_JOIN_TIMEOUT (5 min): the constructor fails fast
  // otherwise (Finding 5 — a shorter reclaim window lets the next tick re-claim, at the same
  // revision, a turn that is still genuinely running past the join timeout).
  private static final long RECLAIM_SECONDS = 600L;

  @BeforeEach
  void setUp() {
    service = new RunPendingAiTurnService(
        pending, conversations, bots, turns, clock, Runnable::run, 16, RECLAIM_SECONDS, OwnerFixtures.lines(conversations));
  }

  private Conversation conversationWith(String... userMessages) {
    Conversation c = Conversation.start(CONV_ID, BOT_ID, JID, NOW.minusSeconds(60));
    int i = 0;
    for (String m : userMessages) {
      c.appendUserMessage(MessageId.of("m" + i++), m, NOW.minusSeconds(5));
    }
    return c;
  }

  private Bot bot() {
    return Bot.create(BOT_ID, UserId.of("u-1"), "Helper", "Friendly", NOW.minusSeconds(86400));
  }

  private void claims(long revision) {
    when(clock.now()).thenReturn(NOW);
    when(pending.claimDue(eq(NOW), any(), anyInt()))
        .thenReturn(List.of(new PendingAiTurn(CONV_ID, BOT_ID, revision)));
  }

  @Test
  void runsTheMergedTurnAndDeletesTheClaimedRevision() {
    claims(2L);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findById(CONV_ID))
        .thenReturn(Optional.of(conversationWith("hola", "buenos dias")));

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 1, 0));
    verify(turns).runAiTurn(
        any(), any(), any(), eq("hola\nbuenos dias"), eq(NOW), eq(NOW.minusSeconds(5)));
    verify(pending).completeIfUnchanged(CONV_ID, 2L);
  }

  /** An empty tail has two possible causes and only ONE of them means "nothing left to say".
   *  This is that one: a deterministic path (a catalog pick, a referral code) or the owner in the
   *  Business app answered inside the window, and nothing has arrived since. Its twin below is the
   *  case that must NOT come out this way — see
   *  {@link #answersAMessageThatArrivedWhileTheTurnWasRunning}. The two were indistinguishable
   *  while {@code runAiTurn} stamped its reply with the wall clock at completion time, and this
   *  test alone happily asserted the losing path as correct. */
  @Test
  void skipsAndCompletesWhenADeterministicPathAlreadyAnsweredInsideTheWindow() {
    claims(1L);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    Conversation answered = conversationWith("hola");
    answered.appendAssistantMessage(MessageId.of("a1"), "¡Hola!", NOW.minusSeconds(2));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(answered));

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 0, 1));
    verify(turns, never()).runAiTurn(any(), any(), any(), any(), any(), any());
    verify(pending).completeIfUnchanged(CONV_ID, 1L);
  }

  /** The twin: the previous turn's own reply is in history, but a message arrived while that turn
   *  was mid-LLM-call and so sits AFTER it. The tail is not empty, and this message — recorded in
   *  the owner's thread and never answered — is exactly what the queue exists to catch. The reply
   *  lands where it does because {@code runAiTurn} stamps it one microsecond past the last message
   *  it consumed; stamped at completion time it would sit at the end instead, the tail would come
   *  back empty, and the row would be deleted with the customer's order unanswered. */
  @Test
  void answersAMessageThatArrivedWhileTheTurnWasRunning() {
    claims(2L);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    Conversation c = Conversation.start(CONV_ID, BOT_ID, JID, NOW.minusSeconds(60));
    c.appendUserMessage(MessageId.of("m1"), "quiero pedir", NOW.minusSeconds(10));
    // The previous turn's reply, stamped 1µs after the message it consumed...
    c.appendAssistantMessage(MessageId.of("a1"), "¿Qué te pongo?", NOW.minusSeconds(10).plusNanos(1_000));
    // ...so this one, which landed five seconds into that turn's LLM call, is still tail.
    c.appendUserMessage(MessageId.of("m2"), "2 marmitas de pollo", NOW.minusSeconds(5));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(c));

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 1, 0));
    verify(turns).runAiTurn(
        any(), any(), any(), eq("2 marmitas de pollo"), eq(NOW), eq(NOW.minusSeconds(5)));
    verify(pending).completeIfUnchanged(CONV_ID, 2L);
  }

  /** An operator can take the conversation over during the window. The queued turn must not
   *  then speak over them. */
  @Test
  void doesNotRunWhenTheBotWasPausedDuringTheWindow() {
    claims(1L);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    Conversation paused = conversationWith("hola");
    paused.pauseBot(NOW.minusSeconds(1));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(paused));

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 0, 1));
    verify(turns, never()).runAiTurn(any(), any(), any(), any(), any(), any());
    verify(pending).completeIfUnchanged(CONV_ID, 1L);
  }

  /** The pause skip above protects customers from the bot speaking over an operator. On the
   *  owner's LIVE admin line the "human" IS the sender, the panel cannot even see the thread to
   *  unpause it, and a stale pause from its customer-era past would silence the agent forever —
   *  so a linked OWNER_ADMIN thread runs its turn, paused or not. */
  @Test
  void runsAPausedThreadWhenItIsTheOwnersAdminLine() {
    claims(1L);
    Bot linked = bot();
    linked.linkAdminPhone("34600000094", NOW.minusSeconds(600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(linked));
    Conversation paused = conversationWith("métricas");
    paused.pauseBot(NOW.minusSeconds(1));
    paused.markOwnerAdmin();
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(paused));

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 1, 0));
    verify(turns).runAiTurn(
        any(), any(), any(), eq("métricas"), eq(NOW), eq(NOW.minusSeconds(5)));
    verify(pending).completeIfUnchanged(CONV_ID, 1L);
  }

  /** Spec 2026-09-05 v2: the kind is sticky, so after an unlink the same OWNER_ADMIN thread is
   *  answered by the CUSTOMER persona and is visible in the panel again — a pause on it now
   *  means what it means everywhere else. Only a live admin line is exempt, judged like the
   *  ingest router does: against bots.admin_phone, never the flag alone. */
  @Test
  void skipsAPausedOwnerThreadWhoseNumberIsNoLongerTheAdminLine() {
    claims(1L);
    Bot unlinked = bot();
    unlinked.linkAdminPhone("34600000000", NOW.minusSeconds(600)); // some other number
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(unlinked));
    Conversation paused = conversationWith("hola");
    paused.pauseBot(NOW.minusSeconds(1));
    paused.markOwnerAdmin();
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(paused));

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 0, 1));
    verify(turns, never()).runAiTurn(any(), any(), any(), any(), any(), any());
    verify(pending).completeIfUnchanged(CONV_ID, 1L);
  }

  @Test
  void completesAndKeepsGoingWhenATurnThrows() {
    claims(1L);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversationWith("hola")));
    doThrow(new RuntimeException("anthropic 529"))
        .when(turns).runAiTurn(any(), any(), any(), any(), any(), any());

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 0, 1));
    // Not retried: the turn may already have sent a reply or run a tool with side effects.
    verify(pending).completeIfUnchanged(CONV_ID, 1L);
  }

  /** Guards the {@code finally} placement in {@code runOne}: it must sit INSIDE the per-turn
   *  try/catch, not hoisted around the whole batch loop in {@code run()}. A broken implementation
   *  that hoists it would complete turn A (the one that throws) but never reach turn B's
   *  completion call — the single-turn throw test above can't tell the two apart. */
  @Test
  void completesEveryTurnInABatchEvenWhenOneThrows() {
    ConversationId convA = ConversationId.of("c-a");
    ConversationId convB = ConversationId.of("c-b");
    when(clock.now()).thenReturn(NOW);
    when(pending.claimDue(eq(NOW), any(), anyInt())).thenReturn(List.of(
        new PendingAiTurn(convA, BOT_ID, 1L),
        new PendingAiTurn(convB, BOT_ID, 1L)));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    Conversation conversationA = Conversation.start(convA, BOT_ID, JID, NOW.minusSeconds(60));
    conversationA.appendUserMessage(MessageId.of("a0"), "hola", NOW.minusSeconds(5));
    Conversation conversationB = Conversation.start(convB, BOT_ID, JID, NOW.minusSeconds(60));
    conversationB.appendUserMessage(MessageId.of("b0"), "hola", NOW.minusSeconds(5));
    when(conversations.findById(convA)).thenReturn(Optional.of(conversationA));
    when(conversations.findById(convB)).thenReturn(Optional.of(conversationB));
    doThrow(new RuntimeException("anthropic 529"))
        .when(turns).runAiTurn(any(), eq(conversationA), any(), any(), any(), any());

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(2, 1, 1));
    verify(pending).completeIfUnchanged(convA, 1L);
    verify(pending).completeIfUnchanged(convB, 1L);
  }

  /** Finding 1's whole point: a throwing {@code completeIfUnchanged} must not escape {@code
   *  runOne} (e.g. a transient Hikari timeout completing one row). Without the inner try/catch,
   *  the exception replaces whatever {@code runOne} would otherwise have returned, so the throwing
   *  turn's own success is lost from {@code answered} and the tick's {@code Result} is wrong even
   *  though the AI turn itself succeeded and the sibling turn completed fine. */
  @Test
  void aThrowingCompletionDoesNotEscapeOrCorruptTheRestOfTheBatch() {
    ConversationId convA = ConversationId.of("c-a");
    ConversationId convB = ConversationId.of("c-b");
    when(clock.now()).thenReturn(NOW);
    when(pending.claimDue(eq(NOW), any(), anyInt())).thenReturn(List.of(
        new PendingAiTurn(convA, BOT_ID, 1L),
        new PendingAiTurn(convB, BOT_ID, 1L)));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    Conversation conversationA = Conversation.start(convA, BOT_ID, JID, NOW.minusSeconds(60));
    conversationA.appendUserMessage(MessageId.of("a0"), "hola", NOW.minusSeconds(5));
    Conversation conversationB = Conversation.start(convB, BOT_ID, JID, NOW.minusSeconds(60));
    conversationB.appendUserMessage(MessageId.of("b0"), "hola", NOW.minusSeconds(5));
    when(conversations.findById(convA)).thenReturn(Optional.of(conversationA));
    when(conversations.findById(convB)).thenReturn(Optional.of(conversationB));
    doThrow(new RuntimeException("hikari timeout"))
        .when(pending).completeIfUnchanged(convA, 1L);

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(2, 2, 0));
    verify(pending).completeIfUnchanged(convA, 1L);
    verify(pending).completeIfUnchanged(convB, 1L);
  }

  @Test
  void completesWhenTheBotOrConversationIsGone() {
    claims(1L);
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    Result result = service.run();

    assertThat(result).isEqualTo(new Result(1, 0, 1));
    verify(pending).completeIfUnchanged(CONV_ID, 1L);
  }

  @Test
  void doesNothingWhenTheQueueIsEmpty() {
    when(clock.now()).thenReturn(NOW);
    when(pending.claimDue(eq(NOW), any(), anyInt())).thenReturn(List.of());

    assertThat(service.run()).isEqualTo(new Result(0, 0, 0));
    verify(turns, never()).runAiTurn(any(), any(), any(), any(), any(), any());
  }

  /** Exercises real concurrency (a genuine background thread, not {@code Runnable::run}) to prove
   *  {@code run()} actually waits for the dispatched turn instead of firing-and-forgetting it. The
   *  turn sleeps before flipping a flag; if {@code run()} returned without joining the batch, the
   *  main thread would sail past the assertion before that flag is ever set. */
  @Test
  void doesNotReturnUntilAllClaimedTurnsHaveFinished() throws Exception {
    claims(1L);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversationWith("hola")));
    AtomicBoolean turnFinished = new AtomicBoolean(false);
    doAnswer(invocation -> {
      Thread.sleep(200);
      turnFinished.set(true);
      return null;
    }).when(turns).runAiTurn(any(), any(), any(), any(), any(), any());

    ExecutorService realExecutor = Executors.newSingleThreadExecutor();
    try {
      RunPendingAiTurnService concurrentService = new RunPendingAiTurnService(
          pending, conversations, bots, turns, clock, realExecutor, 50, RECLAIM_SECONDS, OwnerFixtures.lines(conversations));

      Result result = concurrentService.run();

      assertThat(turnFinished.get())
          .as("run() must not return before the async turn it dispatched has finished")
          .isTrue();
      assertThat(result).isEqualTo(new Result(1, 1, 0));
      verify(pending).completeIfUnchanged(CONV_ID, 1L);
    } finally {
      realExecutor.shutdownNow();
    }
  }

  @Test void queuedManagerTurnCannotFallThroughAfterUnlink() {
    claims(3L);
    Bot bot = bot();
    bot.linkAdminPhone("34555", NOW);
    Conversation thread = Conversation.startManager(CONV_ID, BOT_ID,
        WhatsappJid.ofManager("34555"), NOW.minusSeconds(30));
    thread.appendUserMessage(MessageId.of("m"), "hello", NOW.minusSeconds(3));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(thread));
    assertThat(service.run()).isEqualTo(new Result(1, 0, 1));
    verifyNoInteractions(turns);
    verify(pending).completeIfUnchanged(CONV_ID, 3L);
  }
}
