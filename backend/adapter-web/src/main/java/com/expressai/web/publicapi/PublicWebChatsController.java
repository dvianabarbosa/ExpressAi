package com.expressai.web.publicapi;

import com.expressai.application.port.in.WebChatRelayUseCase;
import com.expressai.application.port.in.WebChatRelayUseCase.OpenedSession;
import com.expressai.application.port.in.WebChatRelayUseCase.PostedMessage;
import com.expressai.domain.entity.WebChatMessage;
import com.expressai.domain.id.WebChatSessionId;
import com.expressai.web.security.ApiKeyAuthentication;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Web chat relay (spec 2026-09-25-web-chat-relay-design §2): a website's chat widget backend
 *  opens a session, posts the visitor's messages, and polls for the owner's replies. */
@RestController
@RequestMapping("/api/v1/web-chats")
public class PublicWebChatsController {

  private final WebChatRelayUseCase relay;

  public PublicWebChatsController(WebChatRelayUseCase relay) {
    this.relay = relay;
  }

  @PostMapping
  public ResponseEntity<Map<String, Object>> open(
      ApiKeyAuthentication auth, @Valid @RequestBody(required = false) OpenRequest request) {
    OpenRequest r = request == null ? new OpenRequest(null, null) : request;
    OpenedSession session = relay.open(auth.botId(), r.visitorName(), r.context());
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("id", session.id().value());
    body.put("code", session.code());
    return ResponseEntity.status(HttpStatus.CREATED).body(body);
  }

  @PostMapping("/{id}/messages")
  public ResponseEntity<Map<String, Object>> post(
      ApiKeyAuthentication auth, @PathVariable String id,
      @Valid @RequestBody PostRequest request) {
    PostedMessage posted = relay.post(auth.botId(), WebChatSessionId.of(id), request.text());
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("seq", posted.seq());
    // sent: on the owner's phone now · queued: held for their 24h window ·
    // received: no phone linked, in the dashboard thread only.
    body.put("delivery", posted.delivery().name().toLowerCase(java.util.Locale.ROOT));
    return ResponseEntity.status(HttpStatus.CREATED).body(body);
  }

  @GetMapping("/{id}/messages")
  public Map<String, Object> list(
      ApiKeyAuthentication auth, @PathVariable String id,
      @RequestParam(defaultValue = "0") long after) {
    List<Map<String, Object>> data =
        relay.messagesAfter(auth.botId(), WebChatSessionId.of(id), after).stream()
            .map(PublicWebChatsController::toJson)
            .toList();
    return Map.of("data", data);
  }

  private static Map<String, Object> toJson(WebChatMessage m) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("seq", m.seq());
    json.put("direction", m.direction() == WebChatMessage.Direction.AGENT ? "agent" : "visitor");
    json.put("text", m.text());
    json.put("created_at", m.createdAt().toString());
    return json;
  }

  record OpenRequest(
      @Size(max = 200) @JsonProperty("visitor_name") String visitorName,
      @Size(max = 20_000) String context) {}

  record PostRequest(@NotBlank @Size(max = 1000) String text) {}
}
