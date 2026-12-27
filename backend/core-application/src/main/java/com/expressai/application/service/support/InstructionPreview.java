package com.expressai.application.service.support;

import com.expressai.application.port.in.TestChatUseCase;
import com.expressai.application.port.in.TestChatUseCase.Command;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.AssistantNotFoundException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

@Component
public class InstructionPreview {
  private final TestChatUseCase chat;

  // Test chat gets its customer context from ingest, which itself needs the owner agent.
  public InstructionPreview(@Lazy TestChatUseCase chat) {
    this.chat = chat;
  }

  public String run(Bot bot, Map<String, Object> args, Duration remaining) {
    if (!(args.getOrDefault("proposalId", args.get("proposal")) instanceof String id) || id.isBlank()
        || !(args.get("questions") instanceof List<?> questions)
        || questions.isEmpty() || questions.size() > 3) {
      return "Error: supply a pending proposalId and one to three questions.";
    }
    List<Command> commands = new ArrayList<>();
    for (Object value : questions) {
      if (!(value instanceof String text) || text.isBlank()
          || text.codePointCount(0, text.length()) > TestChatUseCase.MAX_MESSAGE_CHARS) {
        return "Error: each question needs 1 to 2000 characters.";
      }
      commands.add(new Command(bot.ownerId(), bot.id(), List.of(), text, id));
    }
    // One deadline across all questions, leaving five seconds to open the answering round.
    long budget = remaining.minusSeconds(5).toNanos();
    if (budget <= 0) return "Error: no time for examples this turn. Ask again.";
    long deadline = System.nanoTime() + budget;
    var executor = Executors.newVirtualThreadPerTaskExecutor();
    List<Future<String>> work = new ArrayList<>();
    boolean en = "en".equalsIgnoreCase(bot.language());
    var out = new StringBuilder(en ? "Examples with unapproved instructions (no guarantee)"
        : "Ejemplos con instrucciones sin aprobar (sin garantía)");
    int count = 0;
    try {
      // Each TestChatService call opens its own spend scope on the worker thread.
      for (Command command : commands) {
        work.add(executor.submit(() -> example(command, en)));
      }
      // In the order asked, so a failed or late example still shows which question it was.
      while (count < commands.size()) {
        String question = commands.get(count).message();
        String answer;
        try {
          answer = work.get(count).get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        } catch (ExecutionException failed) {
          answer = question + "\n" + (en ? "Example unavailable." : "Ejemplo no disponible.");
        } catch (TimeoutException late) {
          answer = question + "\n" + (en ? "Time ran out." : "Se agotó el tiempo.");
        }
        out.append("\n\n").append(answer);
        count++;
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } finally {
      work.forEach(task -> task.cancel(true));
      // close() would join a provider call even if it ignores interruption.
      executor.shutdownNow();
    }
    if (count < commands.size()) {
      out.append(en ? "\n\nTime ran out for the remaining examples."
          : "\n\nSe agotó el tiempo para los demás ejemplos.");
    }
    return out.toString();
  }

  private String example(Command command, boolean en) {
    try {
      String answer = switch (chat.reply(command)) {
        case TestChatUseCase.Replied r -> r.reply();
        case TestChatUseCase.RateLimited r -> en ? "Test chat rate limit reached."
            : "Se alcanzó el límite del chat de prueba.";
        case TestChatUseCase.SpendCapReached r -> en ? "AI allowance used up."
            : "Se agotó la asignación de IA.";
        case TestChatUseCase.Unavailable r -> en ? "Model unavailable." : "Modelo no disponible.";
      };
      return command.message() + "\n" + answer;
    } catch (AssistantConflictException | AssistantNotFoundException refused) {
      return command.message() + "\n" + (en ? "No such pending instruction proposal."
          : "No existe esa propuesta de instrucciones pendiente.");
    }
  }
}
