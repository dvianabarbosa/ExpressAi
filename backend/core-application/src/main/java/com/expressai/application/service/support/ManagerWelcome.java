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
  /** To a visitor of the landing page, who has no account yet. */
  public static final String START = "manager_start";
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

  private Optional<TemplateSummary> find(String waba, String name) {
    return templates.listTemplates(waba).stream()
        .filter(t -> name.equals(t.name()) && LANGUAGE.equals(t.language())).findFirst();
  }

  public String status(String waba) {
    return status(waba, NAME);
  }

  public String status(String waba, String name) {
    if (waba == null || waba.isBlank()) return null;
    try {
      return find(waba, name).map(TemplateSummary::status).orElse(null);
    } catch (RuntimeException unavailable) {
      return null;
    }
  }

  /** Asked on every poll of the dashboard, so an approval is trusted for a while. */
  public boolean approved(String waba) {
    return approved(waba, NAME);
  }

  public boolean approved(String waba, String name) {
    if (waba == null || waba.isBlank()) return false;
    Instant now = clock.now();
    Instant until = approvedUntil.get(name + waba);
    if (until != null && now.isBefore(until)) return true;
    boolean approved = "APPROVED".equals(status(waba, name));
    if (approved) approvedUntil.put(name + waba, now.plus(TRUST_APPROVAL));
    else approvedUntil.remove(name + waba);
    return approved;
  }

  private void create(String waba, String name, String asked) {
    if (find(waba, name).isPresent()) return;
    templates.createTemplate(new CreateTemplateCommand(waba, name, LANGUAGE,
        TemplateCategory.UTILITY, List.of(Component.body(
            "Hola, soy tu asistente de administración de ExpressAi. " + asked
                + "¿Configuramos el asistente que responderá a tus clientes?")),
        List.of("Sí, empezar", "No he sido yo")));
  }

  public void submit(String waba) {
    if (waba == null || waba.isBlank()) {
      throw new AssistantConflictException("manager_unavailable", "Manager WABA unavailable.");
    }
    try {
      create(waba, NAME, "Has pedido en el panel que te escriba a este número. ");
      create(waba, START, "Has pedido en nuestra web que te escriba a este número. ");
    } catch (RuntimeException failure) {
      // Meta's own reason ("This WABA is not allowed to create…"): operator-only, no customer data.
      throw new AssistantConflictException("manager_template_failed",
          LogText.bounded(failure.getMessage()));
    }
  }
}
