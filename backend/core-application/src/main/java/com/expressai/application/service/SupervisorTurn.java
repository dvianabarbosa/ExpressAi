package com.expressai.application.service;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.OwnerAiGateway;
import com.expressai.application.port.out.OwnerAiGateway.Continuation;
import com.expressai.application.port.out.OwnerAiGateway.Mode;
import com.expressai.application.port.out.OwnerAiGateway.Request;
import com.expressai.application.port.out.OwnerAiGateway.Result;
import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.application.port.out.OwnerAiGateway.ToolOutcome;
import com.expressai.application.service.support.OwnerAgentToolkit;
import com.expressai.application.service.support.SingleReadGuard;
import com.expressai.application.service.support.WakeToolDispatcher;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.id.ConversationId;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/** One proactive model turn: no history, a few rounds, a short clock. */
@Component
public class SupervisorTurn {

  static final int MAX_ROUNDS = 6;
  static final Duration BUDGET = Duration.ofSeconds(60);
  static final String NOTHING = "NOTHING_TO_REPORT";

  private static final System.Logger log = System.getLogger(SupervisorTurn.class.getName());

  private final OwnerAiGateway ai;
  private final OwnerAgentToolkit toolkit;
  private final WakeToolDispatcher dispatcher;
  private final Clock clock;

  public SupervisorTurn(OwnerAiGateway ai, OwnerAgentToolkit toolkit,
      WakeToolDispatcher dispatcher, Clock clock) {
    this.ai = Objects.requireNonNull(ai);
    this.toolkit = Objects.requireNonNull(toolkit);
    this.dispatcher = Objects.requireNonNull(dispatcher);
    this.clock = Objects.requireNonNull(clock);
  }

  /**
   * @param allowed the conversations a lever may touch
   * @return what to tell the owner, empty text when the model had nothing to report, or an
   *     empty Optional when the turn failed
   */
  public Optional<String> run(Bot bot, Conversation ownerThread, String goal,
      Set<ConversationId> allowed) {
    // Opened here, on the executor thread that makes the paid calls.
    try (var spend = SpendAttribution.forBot(bot.id().value())) {
      Instant startedAt = clock.now();
      String context = toolkit.buildBotContext(bot, ownerThread, startedAt);
      Continuation continuation = null;
      List<ToolOutcome> outcomes = List.of();
      SingleReadGuard readGuard = new SingleReadGuard();
      for (int round = 0; round <= MAX_ROUNDS; round++) {
        Duration spent = Duration.between(startedAt, clock.now());
        boolean allowTools = round < MAX_ROUNDS && spent.compareTo(BUDGET) < 0;
        Result result = ai.process(new Request(Mode.WAKE, context, List.<Message>of(), goal,
            continuation, outcomes, allowTools));
        continuation = result.continuation();
        if (result.truncated()) {
          return Optional.empty();
        }
        if ((result.toolCalls().isEmpty() && !result.paused()) || !allowTools) {
          String reply = result.reply() == null ? "" : result.reply().strip();
          if (reply.isEmpty()) {
            return Optional.empty();
          }
          return Optional.of(reply.contains(NOTHING) ? "" : reply);
        }
        List<ToolOutcome> settled = new ArrayList<>();
        for (ToolCall call : result.toolCalls()) {
          String outcome = readGuard.refuse(call);
          if (outcome == null) {
            outcome = dispatcher.dispatchInWake(bot, ownerThread, call, clock.now(),
                BUDGET.minus(Duration.between(startedAt, clock.now())), allowed);
            readGuard.ran(call, outcome);
          }
          settled.add(new ToolOutcome(call.id(), outcome, outcome.startsWith("Error")));
        }
        outcomes = settled;
      }
      return Optional.empty();
    } catch (RuntimeException ex) {
      log.log(System.Logger.Level.WARNING, "[supervisor] turn failed for bot " + bot.id().value(),
          ex);
      return Optional.empty();
    }
  }
}
