package com.expressai.web.publicapi;

import com.expressai.application.port.in.SendApiTemplateMessageUseCase;
import com.expressai.application.port.in.SendApiTemplateMessageUseCase.Command;
import com.expressai.application.port.in.SendApiTemplateMessageUseCase.QuickReply;
import com.expressai.application.port.in.SendApiTemplateMessageUseCase.Result;
import com.expressai.web.security.ApiKeyAuthentication;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code POST /api/v1/template-messages} (spec 2026-10-18-template-messages-and-inbound-relay).
 *  Errors use the {@code {"code","message"}} body of {@link TemplateMessagesExceptionHandler}. */
@RestController
@RequestMapping("/api/v1/template-messages")
public class PublicTemplateMessagesController {

  private final SendApiTemplateMessageUseCase sendTemplate;

  public PublicTemplateMessagesController(SendApiTemplateMessageUseCase sendTemplate) {
    this.sendTemplate = sendTemplate;
  }

  @PostMapping
  public ResponseEntity<Map<String, String>> send(
      ApiKeyAuthentication auth,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @RequestBody SendTemplateRequest request) {
    List<QuickReply> replies = request.quickReplies() == null ? List.of()
        : request.quickReplies().stream()
            .map(q -> q == null ? null : new QuickReply(q.title(), q.payload()))
            .toList();
    Result result = sendTemplate.send(auth.botId(), new Command(
        idempotencyKey, request.to(), request.template(), request.language(),
        request.bodyParams(), replies, request.buttonParams()));
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(Map.of("id", result.id(), "status", result.status()));
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record SendTemplateRequest(
      String to,
      String template,
      String language,
      @JsonProperty("body_params") List<String> bodyParams,
      @JsonProperty("quick_replies") List<QuickReplyDto> quickReplies,
      @JsonProperty("button_params") List<String> buttonParams) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record QuickReplyDto(String title, String payload) {}
}
