package com.expressai.web.bot;

import com.expressai.application.port.in.ListBotAutomationsUseCase.BotAutomationView;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.ConfigField;
import com.expressai.domain.entity.AutomationRequest;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class BotAutomationDtos {

  private BotAutomationDtos() {}

  /** Owner's "suggest a new automation" submission. */
  public record AutomationRequestSubmission(@NotBlank String description) {}

  /** A filed automation request, for the acknowledgement and the list view. */
  public record AutomationRequestResponse(
      String id, String description, String status, Instant createdAt) {
    public static AutomationRequestResponse from(AutomationRequest request) {
      return new AutomationRequestResponse(
          request.id(), request.description(), request.status().name(), request.createdAt());
    }
  }

  /** One automation in a bot's catalog: its definition, generic config schema, current values, and
   *  enabled state. The client groups by {@code category} and renders a form from {@code
   *  configSchema} (empty when the automation has no generic editor yet). {@code requiredCapability}
   *  is null for universal automations.
   *
   *  <p>{@code locked} means the bot does not hold the required capability and this card is only
   *  here because the automation advertises itself — the client renders it as a teaser with the
   *  request-access action, never as something switchable. */
  public record AutomationResponse(
      String key,
      String displayName,
      String description,
      String category,
      String botCategory,
      String trigger,
      String availability,
      String requiredCapability,
      boolean enabled,
      boolean locked,
      List<ConfigFieldResponse> configSchema,
      Map<String, Object> config,
      List<String> channels) {

    public static AutomationResponse from(BotAutomationView view) {
      AutomationDefinition definition = view.definition();
      return new AutomationResponse(
          definition.key(),
          definition.displayName(),
          definition.description(),
          definition.category().name(),
          definition.botCategory().name(),
          definition.trigger().name(),
          definition.availability().name(),
          definition.requiredCapability().orElse(null),
          view.enabled(),
          view.locked(),
          definition.configSchema().stream().map(ConfigFieldResponse::from).toList(),
          view.config(),
          // Stable order (WhatsApp first) so the UI badges render consistently.
          definition.channels().stream().map(Enum::name).sorted(java.util.Comparator.reverseOrder())
              .toList());
    }
  }

  /** A single editable field of an automation's generic config form. */
  public record ConfigFieldResponse(
      String key, String label, String type, boolean required, Integer min, Integer max,
      String help) {

    public static ConfigFieldResponse from(ConfigField field) {
      return new ConfigFieldResponse(
          field.key(),
          field.label(),
          field.type().name(),
          field.required(),
          field.min().orElse(null),
          field.max().orElse(null),
          field.help().orElse(null));
    }
  }
}
