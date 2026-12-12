package com.expressai.application.service.support;

import com.expressai.domain.enums.Connection;
import java.util.Set;

/** The fixed texts an assistant posts to its owner thread without a model call: the greeting for
 *  a new owner and the line when a channel or a Google tool goes live. Wording is per the bot's
 *  language; anything that is not "en" or "va" is Spanish, the platform default. */
public final class OwnerThreadCopy {

  private OwnerThreadCopy() {}

  /** Who the assistant is, that the owner can try it as a customer, and that it can be put on
   *  WhatsApp (the card under the bubble does that). */
  public static String greeting(String language, String assistantName) {
    return switch (language == null ? "es" : language) {
      case "en" -> "Hi! I'm " + assistantName + ", your assistant. I'll answer your customers "
          + "for you. You can try me right now as if you were a customer, or put me to work on "
          + "your WhatsApp.";
      case "va" -> "Hola! Sóc " + assistantName + ", el teu assistent. Atendré els teus clients "
          + "per tu. Pots provar-me ara mateix com si fores un client, o posar-me a treballar al "
          + "teu WhatsApp.";
      default -> "¡Hola! Soy " + assistantName + ", tu asistente. Atenderé a tus clientes por "
          + "ti. Puedes probarme ahora mismo como si fueras un cliente, o ponerme a trabajar en "
          + "tu WhatsApp.";
    };
  }

  /** Posted when WhatsApp or Instagram becomes connected, or when Google Calendar and/or Gmail
   *  do (one line naming only what is connected). */
  public static String movedIn(String language, Set<Connection> connected) {
    String lang = language == null ? "es" : language;
    boolean calendar = connected.contains(Connection.GOOGLE_CALENDAR);
    boolean gmail = connected.contains(Connection.GMAIL);
    if (calendar || gmail) return googleMovedIn(lang, calendar, gmail);
    String name = connected.contains(Connection.INSTAGRAM) ? "Instagram" : "WhatsApp";
    return switch (lang) {
      case "en" -> "I'm now working on your " + name + ".";
      case "va" -> "Ja treballe al teu " + name + ".";
      default -> "Ya estoy trabajando en tu " + name + ".";
    };
  }

  private static String googleMovedIn(String lang, boolean calendar, boolean gmail) {
    return switch (lang) {
      case "en" -> calendar && gmail ? "I can now use your calendar and send email from your Gmail."
          : calendar ? "I can now use your calendar."
          : "I can now send email from your Gmail.";
      case "va" -> calendar && gmail ? "Ja puc usar el teu calendari i enviar correus des del teu Gmail."
          : calendar ? "Ja puc usar el teu calendari."
          : "Ja puc enviar correus des del teu Gmail.";
      default -> calendar && gmail ? "Ya puedo usar tu calendario y enviar correos desde tu Gmail."
          : calendar ? "Ya puedo usar tu calendario."
          : "Ya puedo enviar correos desde tu Gmail.";
    };
  }
}
