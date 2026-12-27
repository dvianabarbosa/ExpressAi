package com.expressai.web.bot;

import com.expressai.application.port.in.InstructionVersionsUseCase;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bots/{botId}/instruction-versions")
public class InstructionVersionsController {
  private final InstructionVersionsUseCase history;

  public InstructionVersionsController(InstructionVersionsUseCase history) {
    this.history = history;
  }

  @GetMapping
  public History list(@CurrentUser UserId user, @PathVariable String botId) {
    var result = history.list(user, BotId.of(botId));
    return new History(result.locked(), result.versions().stream()
        .map(v -> new Version(v.id(), v.body(), v.source(), v.createdAt())).toList());
  }

  @PostMapping("/{versionId}/restore")
  public Restored restore(@CurrentUser UserId user, @PathVariable String botId,
      @PathVariable String versionId) {
    return new Restored(history.restore(user, BotId.of(botId), versionId));
  }

  record Version(String id, String body, Source source, Instant createdAt) {}
  record History(boolean locked, List<Version> versions) {}
  record Restored(String personality) {}
}
