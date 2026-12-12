package com.expressai.web.bot;

import com.expressai.application.port.in.ConfigureAutomationUseCase;
import com.expressai.application.port.in.ListAutomationRequestsUseCase;
import com.expressai.application.port.in.ListBotAutomationsUseCase;
import com.expressai.application.port.in.RequestAutomationUseCase;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.bot.BotAutomationDtos.AutomationRequestResponse;
import com.expressai.web.bot.BotAutomationDtos.AutomationRequestSubmission;
import com.expressai.web.bot.BotAutomationDtos.AutomationResponse;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Automations catalog for a bot: lists the automations it is eligible for (capability-gated) with
 *  their config schema, current values, and enabled state, and accepts generic schema-driven config
 *  submissions. Backs the dashboard's Automations tab. */
@RestController
@RequestMapping("/api/bots")
public class BotAutomationController {

  private final ListBotAutomationsUseCase listBotAutomations;
  private final ConfigureAutomationUseCase configureAutomation;
  private final RequestAutomationUseCase requestAutomation;
  private final ListAutomationRequestsUseCase listAutomationRequests;

  public BotAutomationController(
      ListBotAutomationsUseCase listBotAutomations,
      ConfigureAutomationUseCase configureAutomation,
      RequestAutomationUseCase requestAutomation,
      ListAutomationRequestsUseCase listAutomationRequests) {
    this.listBotAutomations = listBotAutomations;
    this.configureAutomation = configureAutomation;
    this.requestAutomation = requestAutomation;
    this.listAutomationRequests = listAutomationRequests;
  }

  @GetMapping("/{id}/automations")
  public List<AutomationResponse> listAutomations(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return listBotAutomations
        .list(new ListBotAutomationsUseCase.Command(userId, BotId.of(id)))
        .stream()
        .map(AutomationResponse::from)
        .toList();
  }

  /** Generic, schema-driven config for one automation. Returns the refreshed automation so the
   *  client gets the persisted values back. */
  @PostMapping("/{id}/automations/{key}/config")
  public AutomationResponse configureAutomation(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("key") String key,
      @RequestBody(required = false) Map<String, Object> values) {
    configureAutomation.configure(
        new ConfigureAutomationUseCase.Command(
            userId, BotId.of(id), key, values == null ? Map.of() : values));
    return listBotAutomations
        .list(new ListBotAutomationsUseCase.Command(userId, BotId.of(id)))
        .stream()
        .filter(view -> view.definition().key().equals(key))
        .findFirst()
        .map(AutomationResponse::from)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown automation"));
  }

  /** Files an owner's request for a new automation that doesn't exist yet. */
  @PostMapping("/{id}/automations/requests")
  @ResponseStatus(HttpStatus.CREATED)
  public AutomationRequestResponse requestAutomation(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody AutomationRequestSubmission submission) {
    return AutomationRequestResponse.from(requestAutomation.request(
        new RequestAutomationUseCase.Command(userId, BotId.of(id), submission.description())));
  }

  /** Lists this bot's automation requests (newest first) for its owner. */
  @GetMapping("/{id}/automations/requests")
  public List<AutomationRequestResponse> listRequests(
      @CurrentUser UserId userId, @PathVariable("id") String id) {
    return listAutomationRequests
        .list(new ListAutomationRequestsUseCase.Command(userId, BotId.of(id)))
        .stream()
        .map(AutomationRequestResponse::from)
        .toList();
  }
}
