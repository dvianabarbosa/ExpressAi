package com.expressai.web.bot;

import com.expressai.application.port.in.OwnerThreadUseCase;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** "Ask about your business": the persisted owner conversation of one assistant. A message is
 *  accepted with 202 and answered asynchronously; the dashboard polls with {@code after}. */
@RestController
@RequestMapping("/api/bots/{botId}/owner-thread")
public class OwnerThreadController {

  private final OwnerThreadUseCase ownerThread;

  public OwnerThreadController(OwnerThreadUseCase ownerThread) {
    this.ownerThread = ownerThread;
  }

  @GetMapping
  public ThreadResponse view(@CurrentUser UserId userId, @PathVariable String botId,
      @RequestParam(required = false) String after) {
    OwnerThreadUseCase.View view = ownerThread.view(userId, BotId.of(botId), after);
    return new ThreadResponse(view.conversationId(),
        view.messages().stream().map(MessageDto::from).toList(),
        view.proposals().stream().map(ProposalDto::from).toList(),
        view.unread(), view.working(), view.briefEmail(), view.urgentEmail());
  }

  @PostMapping("/messages")
  public ResponseEntity<MessageDto> send(@CurrentUser UserId userId, @PathVariable String botId,
      @RequestBody SendRequest request) {
    Message message = ownerThread.send(userId, BotId.of(botId), request.text());
    return ResponseEntity.status(HttpStatus.ACCEPTED).body(MessageDto.from(message));
  }

  @PostMapping("/read")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void read(@CurrentUser UserId userId, @PathVariable String botId) {
    ownerThread.markRead(userId, BotId.of(botId));
  }

  @PostMapping("/reset")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void reset(@CurrentUser UserId userId, @PathVariable String botId) {
    ownerThread.reset(userId, BotId.of(botId));
  }

  @PutMapping("/emails")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void emails(@CurrentUser UserId userId, @PathVariable String botId,
      @RequestBody EmailsRequest request) {
    ownerThread.chooseEmails(userId, BotId.of(botId), request.brief(), request.urgent());
  }

  record SendRequest(String text) {}

  record EmailsRequest(boolean brief, boolean urgent) {}

  record ThreadResponse(String conversationId, List<MessageDto> messages,
      List<ProposalDto> proposals, int unread, boolean working, boolean briefEmail,
      boolean urgentEmail) {}

  /** @param actionCard {@code CONNECT_WHATSAPP}, {@code CONNECT_INSTAGRAM} or null */
  record MessageDto(String id, String role, String content, Instant createdAt,
      String actionCard) {
    static MessageDto from(Message m) {
      return new MessageDto(m.id().value(),
          m.role() == MessageRole.USER ? "owner" : "assistant", m.content(), m.createdAt(),
          m.actionCard().map(ActionCard::name).orElse(null));
    }
  }

  record ProposalDto(String id, String kind, String summary, String status,
      Map<String, Object> payload, Instant createdAt, Instant expiresAt) {
    static ProposalDto from(AssistantProposal p) {
      Map<String, Object> payload = p.payload();
      if (p.kind() == AssistantProposal.Kind.DASHBOARD_ACTION) payload = Map.of();
      if (p.kind().instructions()) {
        // The card shows the changed passages. The full text would travel on every poll.
        payload = new LinkedHashMap<>(payload);
        payload.remove("result");
        payload.remove("baseHash");
      }
      return new ProposalDto(p.id(), p.kind().name(), p.summary(), p.status().name(),
          payload, p.createdAt(), p.expiresAt());
    }
  }
}
