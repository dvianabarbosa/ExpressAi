package com.expressai.web.bot;

import com.expressai.application.port.in.TestChatUseCase;
import com.expressai.application.port.in.TestChatUseCase.RateLimited;
import com.expressai.application.port.in.TestChatUseCase.Replied;
import com.expressai.application.port.in.TestChatUseCase.Role;
import com.expressai.application.port.in.TestChatUseCase.SpendCapReached;
import com.expressai.application.port.in.TestChatUseCase.Turn;
import com.expressai.application.port.in.TestChatUseCase.Unavailable;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The dashboard test chat (spec assistant-test-chat). Stateless: the browser sends its transcript
 * with every message. Not-owned and missing bots are both 404 (through the use case), a bad
 * message is 400, the per-bot rate limit is 429 with {@code retryAfterSeconds}, and the monthly
 * spend cap is 402 so the dashboard can tell it apart from a failure.
 */
@RestController
@RequestMapping("/api/bots/{botId}/test-chat")
public class BotTestChatController {

  private final TestChatUseCase testChat;

  public BotTestChatController(TestChatUseCase testChat) {
    this.testChat = testChat;
  }

  @PostMapping
  public ResponseEntity<?> send(
      @CurrentUser UserId userId,
      @PathVariable String botId,
      @RequestBody TestChatRequest request) {
    List<Turn> history = request.history() == null ? List.of() : request.history().stream()
        .map(t -> new Turn(role(t.role()), t.text()))
        .toList();
    var result = testChat.reply(
        new TestChatUseCase.Command(userId, BotId.of(botId), history, request.message(),
            request.proposalId()));
    return switch (result) {
      case Replied r -> ResponseEntity.ok(new TestChatReply(r.reply()));
      case RateLimited r -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
          .header(HttpHeaders.RETRY_AFTER, String.valueOf(r.retryAfterSeconds()))
          .body(new TestChatRefusal("rate_limited", r.retryAfterSeconds()));
      case SpendCapReached r -> ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED)
          .body(new TestChatRefusal("spend_cap_reached", null));
      case Unavailable r -> ResponseEntity.status(HttpStatus.BAD_GATEWAY)
          .body(new TestChatRefusal("model_unavailable", null));
    };
  }

  private static Role role(String raw) {
    if (raw == null) {
      throw new IllegalArgumentException("history role must be customer or assistant");
    }
    return switch (raw.toLowerCase(Locale.ROOT)) {
      case "customer" -> Role.CUSTOMER;
      case "assistant" -> Role.ASSISTANT;
      default -> throw new IllegalArgumentException(
          "history role must be customer or assistant, not " + raw);
    };
  }

  record TestChatTurn(String role, String text) {}

  record TestChatRequest(List<TestChatTurn> history, String message, String proposalId) {}

  record TestChatReply(String reply) {}

  record TestChatRefusal(String error, Long retryAfterSeconds) {}
}
