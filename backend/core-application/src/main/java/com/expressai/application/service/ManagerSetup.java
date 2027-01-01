package com.expressai.application.service;

import static com.expressai.application.service.support.ManagerText.say;

import com.expressai.application.port.in.CreateBotUseCase;
import com.expressai.application.port.in.CreateBotUseCase.DraftCommand;
import com.expressai.application.port.in.ManagerMessagesUseCase.Incoming;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerLinks.Link;
import com.expressai.application.port.out.ManagerLinks.Setup;
import com.expressai.application.service.support.PhoneNumbers;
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
    return say(lang, "✅ Teléfono vinculado. Desde ahora soy tu administrador: te ayudo a montar tu"
            + " negocio y a llevarlo desde este chat.",
        "✅ Phone linked. From now on I’m your administrator: I’ll help you set up your business"
            + " and run it from this chat.",
        "✅ Telèfon vinculat. Des d’ara soc el teu administrador: t’ajude a muntar el teu negoci i"
            + " a portar-lo des d’este xat.") + "\n\n" + name(lang);
  }

  private static String name(String lang) {
    return say(lang, "¿Cómo se llama tu negocio?", "What’s the name of your business?",
        "Com es diu el teu negoci?") + "\n/es · /en · /va";
  }

  private static String number(String lang) {
    return say(lang, "¿Qué número de WhatsApp atenderá a tus clientes? Escríbelo con el prefijo del"
            + " país, o responde «este» si es el de este teléfono.",
        "Which WhatsApp number will answer your customers? Type it with its country code, or reply"
            + " “this” if it’s the one on this phone.",
        "Quin número de WhatsApp atendrà els teus clients? Escriu-lo amb el prefix del país, o"
            + " respon «este» si és el d’este telèfon.");
  }

  private static String description(String lang) {
    return say(lang, "¿A qué se dedica? Cuéntame los servicios, horarios y precios.",
        "What does it do? Tell me about services, hours and prices.",
        "A què es dedica? Conta’m els serveis, horaris i preus.");
  }

  /** The first of the questions the manager goes on with (SETTING UP in its prompt). */
  private static String instructions(String lang) {
    return say(lang, "Mientras tanto seguimos aquí, paso a paso: primero cómo debe responder, luego"
            + " los recordatorios y después las herramientas que quieras usar.\n\n¿Cómo quieres que"
            + " hable tu asistente con tus clientes, y qué debe hacer o no hacer nunca?",
        "Meanwhile we carry on here, step by step: first how it should answer, then reminders, then"
            + " the tools you want to use.\n\nHow should your assistant talk to your customers, and"
            + " what must it always or never do?",
        "Mentrestant continuem ací, pas a pas: primer com ha de respondre, després els recordatoris"
            + " i després les ferramentes que vulgues usar.\n\nCom vols que parle el teu assistent"
            + " amb els teus clients, i què ha de fer o no fer mai?");
  }

  /** International digits, or null. A nine-digit Spanish number gets its prefix, as on the
   * dashboard's first screen. */
  private static String customerNumber(String text, String own) {
    if (text.matches("(es |és )?(este|esta|aquest|this)( mismo| mateix| one)?[.!]?")) return own;
    if (!text.matches("[+]?[0-9 ().-]+")) return null;
    String digits = PhoneNumbers.digitsOnly(text);
    if (digits == null) return null;
    if (!text.startsWith("+")) {
      if (digits.startsWith("00")) digits = digits.substring(2);
      else if (digits.matches("[6-9][0-9]{8}")) digits = "34" + digits;
    }
    return digits.matches("[1-9][0-9]{8,14}") ? digits : null;
  }

  String answer(ManagerLinks links, Link link, Incoming message, String text, Instant now) {
    Setup step = links.setup(link);
    String lang = step.language();
    String command = text.toLowerCase(Locale.ROOT);
    if (command.matches("/(es|en|va)")) {
      lang = command.substring(1);
      links.setup(link, new Setup(step.name() == null ? "" : step.name(), step.number(), lang));
      return step.name() == null || step.name().isEmpty() ? name(lang)
          : step.number() == null ? number(lang) : description(lang);
    }
    boolean first = step.name() == null || step.name().isEmpty();
    String question = first ? name(lang) : step.number() == null ? number(lang) : description(lang);
    if (step.name() == null || command.equals("/reset")) {
      links.setup(link, new Setup("", null, lang));
    }
    if (message.voice() != null || message.media() != null || text.isBlank() || text.indexOf(0) >= 0) {
      return say(lang, "Responde con texto, por favor.", "Please reply in text.",
          "Respon amb text, per favor.") + " " + question;
    }
    if (step.name() == null || command.equals("/reset")) return name(lang);
    if (first) {
      if (text.length() > 100) {
        return say(lang, "El nombre admite hasta 100 caracteres.", "Use up to 100 characters.",
            "El nom admet fins a 100 caràcters.") + " " + name(lang);
      }
      links.setup(link, new Setup(text, null, lang));
      return number(lang);
    }
    if (step.number() == null) {
      String digits = customerNumber(command, link.phone());
      if (digits == null) {
        return say(lang, "No reconozco ese número.", "I don’t recognise that number.",
            "No reconec eixe número.") + " " + number(lang);
      }
      if (links.managerDigits(digits)) {
        return say(lang, "Ese es mi número. Tu asistente necesita uno tuyo.",
            "That’s my number. Your assistant needs one of yours.",
            "Eixe és el meu número. El teu assistent en necessita un de teu.") + " " + number(lang);
      }
      links.setup(link, new Setup(step.name(), digits, lang));
      return description(lang);
    }

    // The number sent twice is not what the business does.
    if (text.matches("[+]?[0-9 ().-]+")) return description(lang);

    BusinessProfile profile;
    try {
      profile = new BusinessProfile(null, text, null, null, null, "+" + step.number(), null, null);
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
      links.setup(link, new Setup(null, null, lang));
      String customers = "+" + step.number();
      return say(lang, "Tu asistente está listo. Falta conectar el " + customers + " con Meta."
              + "\n\nEse número debe estar en la app WhatsApp Business, y la seguirás usando igual."
              + " Abre este enlace, mejor en un ordenador y con ese teléfono a mano:",
          "Your assistant is ready. Next, connect " + customers + " with Meta."
              + "\n\nThat number must be on the WhatsApp Business app, and you keep using it as now."
              + " Open this link, best on a computer and with that phone at hand:",
          "El teu assistent està preparat. Falta connectar el " + customers + " amb Meta."
              + "\n\nEixe número ha d’estar en l’app WhatsApp Business, i la continuaràs usant igual."
              + " Obri este enllaç, millor en un ordinador i amb eixe telèfon a mà:")
          + "\n" + base + "/dashboard/bots/" + draft.id().value() + DashboardActions.CONNECT_WHATSAPP
          + "\n\n" + instructions(lang);
    } catch (PlanLimitExceededException limit) {
      return say(lang, "Has alcanzado el límite de asistentes de tu plan.",
          "You’ve reached your plan’s assistant limit.",
          "Has arribat al límit d’assistents del teu pla.") + "\n" + base + "/dashboard/account";
    }
  }
}
