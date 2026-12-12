package com.expressai.application.service;

import com.expressai.application.port.in.TestChatUseCase;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.AiGateway.ToolResult;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.spend.AiSpendRefusedException;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.spend.SpendGuard;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * The dashboard test chat (spec assistant-test-chat): one customer turn on the same business
 * context a WhatsApp customer gets ({@link CustomerTurnContext}), with an empty customer, nothing
 * persisted and every tool call stubbed.
 *
 * <p>The stub is generic on purpose. Any tool the model picks — payment link, booking, handoff,
 * memory, email, and every tool added after this class — answers "TEST MODE: not run" without a
 * per-tool branch, so a new tool can never acquire a real effect here by default. Server-side web
 * search runs inside the model call and is a read, which the spec allows.
 */
@Service
public class TestChatService implements TestChatUseCase {

  private static final System.Logger log = System.getLogger(TestChatService.class.getName());

  /** Synthetic ids for the transient history; these messages are never saved. */
  private static final ConversationId TEST_THREAD = ConversationId.of("test-chat");

  private final BotRepository bots;
  private final AiGateway ai;
  private final CustomerTurnContext.Source context;
  private final Clock clock;
  private final TestChatRateLimiter limiter = new TestChatRateLimiter();
  private SpendGuard spendGuard = SpendGuard.OPEN;

  public TestChatService(
      BotRepository bots, AiGateway ai, CustomerTurnContext.Source context, Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.ai = Objects.requireNonNull(ai, "ai");
    this.context = Objects.requireNonNull(context, "context");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  /** Setter-injected so hand-built tests keep the spend cap off. */
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  public void setSpendGuard(SpendGuard spendGuard) {
    this.spendGuard = spendGuard == null ? SpendGuard.OPEN : spendGuard;
  }

  @Override
  public Result reply(Command command) {
    // Not-owned reads as not-found: the test chat must not confirm that someone else's bot exists.
    Bot bot = bots.findById(command.botId())
        .filter(b -> b.ownerId().equals(command.ownerId()))
        .orElseThrow(() -> new BotNotFoundException(command.botId()));

    String message = command.message() == null ? "" : command.message().strip();
    if (message.isEmpty()) {
      throw new IllegalArgumentException("message must not be blank");
    }
    if (message.codePointCount(0, message.length()) > MAX_MESSAGE_CHARS) {
      throw new IllegalArgumentException(
          "message must be at most " + MAX_MESSAGE_CHARS + " characters");
    }

    Instant now = clock.now();
    long retryAfter = limiter.tryAdmit(bot.id().value(), now);
    if (retryAfter > 0) {
      return new RateLimited(retryAfter);
    }

    try (var scope = SpendAttribution.forBot(bot.id().value())) {
      if (!spendGuard.canSpend(bot.id().value(), AiProvider.ANTHROPIC)) {
        return new SpendCapReached();
      }
      CustomerTurnContext business = context.customerTurnContext(bot, now);
      AiRequest request = business.request(
          history(command.history(), now),
          message,
          IngestIncomingWhatsappMessageService.joinNonBlank(
              business.menuContext(), business.referralPromoContext(), TEST_MODE_DIRECTIVE),
          false,
          null,
          List.of(),
          null);

      String reply;
      try {
        AiResult initial = ai.processMessage(request);
        reply = initial.reply();
        if (initial.toolCalls() != null && !initial.toolCalls().isEmpty()) {
          reply = ai.processWithToolResults(request, stub(initial.toolCalls()));
        }
      } catch (AiSpendRefusedException e) {
        // The allowance ran out, or the owner's own key failed, during the call.
        return new SpendCapReached();
      } catch (RuntimeException e) {
        // Logged here because nothing else would: the owner only sees "try again".
        log.log(System.Logger.Level.WARNING,
            "[test-chat] model call failed for bot {0}: {1}", bot.id().value(), e.toString());
        return new Unavailable();
      }
      return new Replied(reply == null || reply.isBlank() ? "…" : reply);
    }
  }

  /** The last {@link #MAX_HISTORY} turns as transient messages, oldest first, each capped. */
  private static List<Message> history(List<Turn> turns, Instant now) {
    List<Turn> recent = turns.size() <= MAX_HISTORY
        ? turns : turns.subList(turns.size() - MAX_HISTORY, turns.size());
    List<Message> out = new ArrayList<>(recent.size());
    Instant at = now.minusSeconds(recent.size() + 1L);
    int i = 0;
    for (Turn turn : recent) {
      String text = turn.text() == null ? "" : capped(turn.text());
      if (text.isBlank()) {
        continue;
      }
      MessageRole role = turn.role() == Role.ASSISTANT ? MessageRole.ASSISTANT : MessageRole.USER;
      out.add(Message.of(MessageId.of("test-" + i++), TEST_THREAD, role, text, at));
      at = at.plusSeconds(1);
    }
    return out;
  }

  private static String capped(String text) {
    if (text.codePointCount(0, text.length()) <= MAX_MESSAGE_CHARS) {
      return text;
    }
    return text.substring(0, text.offsetByCodePoints(0, MAX_MESSAGE_CHARS));
  }

  private static List<ToolResult> stub(List<ToolCall> calls) {
    List<ToolResult> results = new ArrayList<>(calls.size());
    for (ToolCall call : calls) {
      results.add(new ToolResult(call.name(),
          "TEST MODE: `" + call.name() + "` was NOT run and nothing happened. This is the "
              + "owner testing you from their dashboard. Tell them, in your own voice, what would "
              + "happen in a real conversation. Never say it was done, sent, booked or saved."));
    }
    return results;
  }

  /** Folded into the menu context like the other channel directives. */
  static final String TEST_MODE_DIRECTIVE =
      "TEST MODE: the business owner is testing you from their dashboard, writing as a "
          + "customer would. Answer exactly as you would answer a real customer. Actions you "
          + "take with tools are not carried out in this test: when you would send a payment "
          + "link, book, hand the chat to a person, remember something or send anything, say "
          + "what would happen in a real conversation instead of claiming it happened.";
}
