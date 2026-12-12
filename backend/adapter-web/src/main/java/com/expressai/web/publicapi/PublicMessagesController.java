package com.expressai.web.publicapi;

import com.expressai.application.port.in.SendApiMessageUseCase;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.expressai.domain.id.ConversationId;
import com.expressai.web.security.ApiKeyAuthentication;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/messages")
public class PublicMessagesController {

  private final SendApiMessageUseCase sendMessage;

  public PublicMessagesController(SendApiMessageUseCase sendMessage) {
    this.sendMessage = sendMessage;
  }

  @PostMapping
  public ResponseEntity<Map<String, Object>> send(
      ApiKeyAuthentication auth, @Valid @RequestBody SendMessageRequest request) {
    Map<String, Object> message = sendMessage.send(
        auth.botId(), ConversationId.of(request.customerId()), request.text());
    return ResponseEntity.status(HttpStatus.CREATED).body(message);
  }

  record SendMessageRequest(
      @NotBlank @JsonProperty("customer_id") String customerId,
      @NotBlank @Size(max = 4096) String text) {}
}
