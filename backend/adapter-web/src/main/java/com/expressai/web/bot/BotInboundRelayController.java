package com.expressai.web.bot;

import com.expressai.application.port.in.ConfigureInboundRelayUseCase;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.security.CurrentUser;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Settings → Integrations: relay-only switch (spec 2026-10-18 §5). Ownership → 403 through the
 *  use case; a bot without Integrations → 409. */
@RestController
@RequestMapping("/api/bots/{botId}/inbound-relay")
public class BotInboundRelayController {

  private final ConfigureInboundRelayUseCase relay;

  public BotInboundRelayController(ConfigureInboundRelayUseCase relay) {
    this.relay = relay;
  }

  @PutMapping
  public ResponseEntity<Void> set(
      @CurrentUser UserId userId, @PathVariable String botId, @RequestBody RelayRequest request) {
    relay.setRelayOnly(userId, BotId.of(botId), request.relayOnly());
    return ResponseEntity.noContent().build();
  }

  record RelayRequest(boolean relayOnly) {}
}
