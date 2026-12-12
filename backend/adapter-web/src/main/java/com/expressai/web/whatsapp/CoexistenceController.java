package com.expressai.web.whatsapp;

import com.expressai.application.port.in.DisconnectWhatsappNumberUseCase;
import com.expressai.application.port.in.OnboardCoexistenceNumberUseCase;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.bot.BotDtos.BotResponse;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * WhatsApp Embedded Signup + Coexistence onboarding. {@code GET /config} hands the browser the
 * public ids it needs to launch Meta's FB.login flow; {@code POST /onboard} runs the server side
 * (exchange the code, subscribe our app to the WABA, attach the number to the owner's draft bot in
 * coexistence mode). Both are gated by {@code expressai.features.coexistence-enabled} so the flow
 * can be killed quickly if Meta has an outage.
 */
@RestController
@RequestMapping("/api/whatsapp/coexistence")
public class CoexistenceController {

  private final OnboardCoexistenceNumberUseCase onboard;
  private final DisconnectWhatsappNumberUseCase disconnect;
  private final boolean enabled;
  private final String appId;
  private final String configId;
  private final String graphVersion;

  public CoexistenceController(
      OnboardCoexistenceNumberUseCase onboard,
      DisconnectWhatsappNumberUseCase disconnect,
      @Value("${expressai.features.coexistence-enabled:true}") boolean enabled,
      @Value("${expressai.whatsapp.embedded-signup.app-id:}") String appId,
      @Value("${expressai.whatsapp.embedded-signup.config-id:}") String configId,
      @Value("${expressai.whatsapp.embedded-signup.graph-version:${expressai.whatsapp.waba.api-version:v21.0}}")
          String graphVersion) {
    this.onboard = onboard;
    this.disconnect = disconnect;
    this.enabled = enabled;
    this.appId = appId;
    this.configId = configId;
    this.graphVersion = graphVersion;
  }

  @GetMapping("/config")
  public ConfigResponse config() {
    return new ConfigResponse(appId, configId, graphVersion, enabled);
  }

  @PostMapping("/onboard")
  public BotResponse onboard(@CurrentUser UserId userId, @Valid @RequestBody OnboardRequest request) {
    if (!enabled) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "WhatsApp Coexistence onboarding is currently disabled.");
    }
    try {
      Bot bot = onboard.onboard(new OnboardCoexistenceNumberUseCase.Command(
          userId,
          BotId.of(request.botId()),
          request.code(),
          request.wabaId(),
          request.phoneNumberId()));
      return BotResponse.from(bot);
    } catch (IllegalStateException ex) {
      // e.g. the number is already connected to another bot.
      throw new ResponseStatusException(HttpStatus.CONFLICT, ex.getMessage());
    }
  }

  /**
   * Disconnects a bot's WhatsApp number: unsubscribes our app from the WABA and clears the local
   * binding (→ DISCONNECTED). Deliberately not gated by {@code coexistence-enabled}: an owner must
   * be able to unbind even while onboarding is disabled (e.g. during a Meta outage).
   */
  @PostMapping("/disconnect")
  public BotResponse disconnect(
      @CurrentUser UserId userId, @Valid @RequestBody DisconnectRequest request) {
    Bot bot = disconnect.disconnect(
        new DisconnectWhatsappNumberUseCase.Command(userId, BotId.of(request.botId())));
    return BotResponse.from(bot);
  }

  public record OnboardRequest(
      @NotBlank String botId,
      @NotBlank String code,
      @NotBlank String wabaId,
      @NotBlank String phoneNumberId) {}

  public record DisconnectRequest(@NotBlank String botId) {}

  /** Public config for the browser SDK. Never includes the app secret. */
  public record ConfigResponse(String appId, String configId, String graphVersion, boolean enabled) {}
}
