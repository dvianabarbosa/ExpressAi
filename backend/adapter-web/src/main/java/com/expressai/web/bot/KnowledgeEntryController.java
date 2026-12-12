package com.expressai.web.bot;

import com.expressai.application.port.in.KnowledgeEntryUseCase;
import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bots/{botId}/knowledge-entries")
public class KnowledgeEntryController {

  public record EntryRequest(String title, String body) {}

  public record EntryResponse(String id, String title, String body, String source) {
    static EntryResponse from(BotKnowledgeEntry e) {
      return new EntryResponse(e.id(), e.title(), e.body(), e.source().name());
    }
  }

  private final KnowledgeEntryUseCase entries;

  public KnowledgeEntryController(KnowledgeEntryUseCase entries) {
    this.entries = entries;
  }

  @GetMapping
  public List<EntryResponse> list(
      @CurrentUser UserId userId, @PathVariable String botId) {
    return entries.list(userId, BotId.of(botId)).stream().map(EntryResponse::from).toList();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public EntryResponse create(@CurrentUser UserId userId, @PathVariable String botId,
      @RequestBody EntryRequest request) {
    return EntryResponse.from(
        entries.create(userId, BotId.of(botId), request.title(), request.body()));
  }

  @PutMapping("/{entryId}")
  public EntryResponse update(@CurrentUser UserId userId, @PathVariable String botId,
      @PathVariable String entryId, @RequestBody EntryRequest request) {
    return EntryResponse.from(
        entries.update(userId, BotId.of(botId), entryId, request.title(), request.body()));
  }

  @DeleteMapping("/{entryId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@CurrentUser UserId userId, @PathVariable String botId,
      @PathVariable String entryId) {
    entries.delete(userId, BotId.of(botId), entryId);
  }
}
