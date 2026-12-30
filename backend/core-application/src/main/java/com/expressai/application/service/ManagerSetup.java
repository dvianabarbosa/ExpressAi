package com.expressai.application.service;

import static com.expressai.application.service.support.ManagerText.say;

import com.expressai.application.port.in.CreateBotUseCase;
import com.expressai.application.port.in.CreateBotUseCase.DraftCommand;
import com.expressai.application.port.in.ManagerMessagesUseCase.Incoming;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerLinks.Link;
import com.expressai.application.port.out.ManagerLinks.Setup;
import com.expressai.domain.exception.PlanLimitExceededException;
import com.expressai.domain.valuetype.BusinessProfile;
import java.time.Instant;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Questions and answer writes run inside the message claim. Only the reply leaves it. */
@Component
public class ManagerSetup {
  private final CreateBotUseCase create;
  private final String base;

  public ManagerSetup(CreateBotUseCase create, @Value("${expressai.app.base-url}") String base) {
    this.create = create;
    this.base = base.replaceFirst("/+$", "");
  }

  static String welcome(String lang) {
    return say(lang, "✅ Teléfono vinculado.", "✅ Phone linked.", "✅ Telèfon vinculat.")
        + " " + name(lang);
  }

  private static String name(String lang) {
    return say(lang, "¿Cómo se llama tu negocio?", "What’s the name of your business?",
        "Com es diu el teu negoci?") + "\n/es · /en · /va";
  }

  private static String description(String lang) {
    return say(lang, "¿A qué se dedica? Cuéntame los servicios, horarios y precios.",
        "What does it do? Tell me about services, hours and prices.",
        "A què es dedica? Conta’m els serveis, horaris i preus.");
  }

  String answer(ManagerLinks links, Link link, Incoming message, String text, Instant now) {
    Setup step = links.setup(link);
    String lang = step.language();
    String command = text.toLowerCase(Locale.ROOT);
    if (command.matches("/(es|en|va)")) {
      lang = command.substring(1);
      links.setup(link, new Setup(step.name() == null ? "" : step.name(), lang));
      return step.name() == null || step.name().isEmpty() ? name(lang) : description(lang);
    }
    boolean first = step.name() == null || step.name().isEmpty();
    if (step.name() == null || command.equals("/reset")) {
      links.setup(link, new Setup("", lang));
    }
    if (message.voice() != null || message.media() != null || text.isBlank() || text.indexOf(0) >= 0) {
      return say(lang, "Responde con texto, por favor.", "Please reply in text.",
          "Respon amb text, per favor.") + " " + (first ? name(lang) : description(lang));
    }
    if (step.name() == null || command.equals("/reset")) return name(lang);
    if (first) {
      if (text.length() > 100) {
        return say(lang, "El nombre admite hasta 100 caracteres.", "Use up to 100 characters.",
            "El nom admet fins a 100 caràcters.") + " " + name(lang);
      }
      links.setup(link, new Setup(text, lang));
      return description(lang);
    }

    BusinessProfile profile;
    try {
      profile = new BusinessProfile(null, text, null, null, null, null, null, null);
    } catch (IllegalArgumentException tooLong) {
      return say(lang, "Resume la descripción en 500 caracteres como máximo.",
          "Please use up to 500 characters for the description.",
          "Resum la descripció en 500 caràcters com a màxim.");
    }
    try {
      var draft = create.createDraft(new DraftCommand(link.userId(), step.name(), text,
          // Bot currently supports es/en. The setup conversation also supports Valencian.
          null, null, profile, "va".equals(lang) ? "es" : lang));
      links.choose(link, draft.id(), now).orElseThrow();
      links.setup(link, new Setup(null, lang));
      return say(lang, "Tu asistente está listo. Conecta el número para tus clientes aquí.",
          "Your assistant is ready. Connect your customer number here.",
          "El teu assistent està preparat. Connecta el número per als clients ací.")
          + "\n" + base + "/dashboard/bots/" + draft.id().value();
    } catch (PlanLimitExceededException limit) {
      return say(lang, "Has alcanzado el límite de asistentes de tu plan.",
          "You’ve reached your plan’s assistant limit.",
          "Has arribat al límit d’assistents del teu pla.") + "\n" + base + "/dashboard/account";
    }
  }
}
