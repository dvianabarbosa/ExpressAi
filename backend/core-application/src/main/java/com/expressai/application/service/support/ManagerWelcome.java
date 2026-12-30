package com.expressai.application.service.support;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerPool.Line;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.Component;
import com.expressai.application.port.out.WhatsappTemplateGateway.CreateTemplateCommand;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateCategory;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.exception.AssistantConflictException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@org.springframework.stereotype.Component
public class ManagerWelcome {
  public static final String NAME = "manager_welcome";
  public static final String LANGUAGE = "es_ES";
  private static final Duration TRUST_APPROVAL = Duration.ofMinutes(5);
  private final Map<String, Instant> approvedUntil = new ConcurrentHashMap<>();
  private final Clock clock;
  private final WhatsappTemplateGateway templates;
  private final ManagerLinks links;
  private final ManagerNumber settings;

  public ManagerWelcome(WhatsappTemplateGateway templates, ManagerLinks links, ManagerNumber settings,
      Clock clock) {
    this.clock = clock;
    this.templates = templates;
    this.links = links;
    this.settings = settings;
  }

  public String settingsWaba() {
    return settings.wabaId().isBlank() ? links.managerWaba().orElse(null) : settings.wabaId();
  }

  public String waba(Line line) {
    return settings.matches(line.phoneId()) ? settingsWaba() : line.wabaId();
  }

  private Optional<TemplateSummary> find(String waba) {
    return templates.listTemplates(waba).stream()
        .filter(t -> NAME.equals(t.name()) && LANGUAGE.equals(t.language())).findFirst();
  }

  public String status(String waba) {
    if (waba == null || waba.isBlank()) return null;
    try {
      return find(waba).map(TemplateSummary::status).orElse(null);
    } catch (RuntimeException unavailable) {
      return null;
    }
  }

  /** Asked on every poll of the dashboard, so an approval is trusted for a while. */
  public boolean approved(String waba) {
    if (waba == null || waba.isBlank()) return false;
    Instant now = clock.now();
    Instant until = approvedUntil.get(waba);
    if (until != null && now.isBefore(until)) return true;
    boolean approved = "APPROVED".equals(status(waba));
    if (approved) approvedUntil.put(waba, now.plus(TRUST_APPROVAL));
    else approvedUntil.remove(waba);
    return approved;
  }

  public void submit(String waba) {
    if (waba == null || waba.isBlank()) {
      throw new AssistantConflictException("manager_unavailable", "Manager WABA unavailable.");
    }
    try {
      if (find(waba).isEmpty()) {
        templates.createTemplate(new CreateTemplateCommand(waba, NAME, LANGUAGE,
            TemplateCategory.UTILITY, List.of(Component.body(
                "Hola, soy tu asistente de administración de ExpressAi. "
                    + "Has pedido en el panel que te escriba a este número. "
                    + "¿Configuramos el asistente que responderá a tus clientes?")),
            List.of("Sí, empezar", "No he sido yo")));
      }
    } catch (RuntimeException failure) {
      // Meta's own reason ("This WABA is not allowed to create…"): operator-only, no customer data.
      throw new AssistantConflictException("manager_template_failed",
          LogText.bounded(failure.getMessage()));
    }
  }
}
