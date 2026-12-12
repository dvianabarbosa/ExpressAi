package com.expressai.application.whatsapp;

import java.util.Locale;

/** Configuration for the customer survey command (e.g. {@code /encuesta}). When a customer sends
 *  the {@link #command()} text, the bot replies with an interactive WhatsApp Flow ({@link #flowId()})
 *  instead of going through the AI. A blank {@code flowId} disables the feature entirely.
 *
 *  <p>{@code phoneNumberId} optionally scopes the command to a single bot's WABA number — leave it
 *  blank to enable for every bot. The flow itself must already be PUBLISHED on the WABA. */
public record SurveyCommandSettings(
    String command,
    String flowId,
    String phoneNumberId,
    String ctaText,
    String headerText,
    String bodyText,
    String screen) {

  /** Feature is live only when both a trigger command and a target flow are configured. */
  public boolean isEnabled() {
    return notBlank(command) && notBlank(flowId) && notBlank(screen);
  }

  /** True when this command is enabled for the given bot WABA phone-number id (blank = all bots). */
  public boolean appliesTo(String botPhoneNumberId) {
    return isEnabled()
        && (!notBlank(phoneNumberId) || phoneNumberId.equals(botPhoneNumberId));
  }

  /** True when the inbound text is the survey trigger (case-insensitive, trimmed). */
  public boolean matches(String text) {
    return text != null && notBlank(command)
        && text.trim().toLowerCase(Locale.ROOT).equals(command.trim().toLowerCase(Locale.ROOT));
  }

  private static boolean notBlank(String value) {
    return value != null && !value.isBlank();
  }
}
