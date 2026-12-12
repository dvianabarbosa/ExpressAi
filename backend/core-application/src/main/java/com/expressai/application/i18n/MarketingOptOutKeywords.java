package com.expressai.application.i18n;

import java.util.Set;

/**
 * Detects marketing opt-out / opt-in intent from an inbound WhatsApp message. Matches the common
 * unsubscribe keywords in both English and Spanish (the app's two languages), so a customer can
 * stop announcements by replying "STOP" / "BAJA" regardless of the bot's configured language —
 * the WhatsApp-standard self-service mechanism, which works for any template (no button required).
 *
 * <p>Matching is whole-message and case/accent/punctuation-insensitive, so an ordinary sentence
 * that merely contains the word "stop" does not accidentally unsubscribe the customer.
 */
public final class MarketingOptOutKeywords {

  private MarketingOptOutKeywords() {}

  /** Payload carried by an unsubscribe quick-reply button, when a template provides one. */
  public static final String OPT_OUT_BUTTON_PAYLOAD = "MARKETING_OPT_OUT";

  public enum Intent { OPT_OUT, OPT_IN, NONE }

  private static final Set<String> OPT_OUT = Set.of(
      "stop", "unsubscribe", "unsub", "cancel",
      "baja", "darme de baja", "cancelar", "parar", "no molestar", "no mas", "basta");

  private static final Set<String> OPT_IN = Set.of(
      "start", "subscribe", "resume",
      "alta", "suscribir", "suscribirme", "reanudar");

  /** Terms that mark a quick-reply button as an unsubscribe button. Unlike {@link #classify}, this
   *  is a <em>contains</em> match (button labels are short and deliberate, e.g. "Cancelar
   *  suscripción", "Unsubscribe", "🚫 No recibir más"), so a friendly multi-word label still
   *  registers as the opt-out button. */
  private static final Set<String> UNSUB_BUTTON_TERMS = Set.of(
      "unsubscribe", "opt out", "stop promotions",
      "baja", "cancelar", "no recibir", "dejar de recibir", "suscrip", "no molestar");

  /** True when a quick-reply button's label identifies it as the unsubscribe button. */
  public static boolean isUnsubscribeButtonLabel(String label) {
    String n = normalize(label);
    if (n.isEmpty()) return false;
    return UNSUB_BUTTON_TERMS.stream().anyMatch(n::contains);
  }

  /** Classifies an inbound message; {@code NONE} when it is not an opt-out/opt-in keyword. */
  public static Intent classify(String text) {
    String n = normalize(text);
    if (n.isEmpty()) return Intent.NONE;
    if (OPT_OUT.contains(n)) return Intent.OPT_OUT;
    if (OPT_IN.contains(n)) return Intent.OPT_IN;
    return Intent.NONE;
  }

  /** Lowercase, strip accents, drop leading/trailing non-letters, collapse inner whitespace. */
  private static String normalize(String text) {
    if (text == null) return "";
    String stripped = java.text.Normalizer.normalize(text.trim().toLowerCase(), java.text.Normalizer.Form.NFD)
        .replaceAll("\\p{M}+", "");
    // Trim surrounding punctuation/emoji and collapse internal whitespace.
    stripped = stripped.replaceAll("^[^a-z]+", "").replaceAll("[^a-z]+$", "");
    return stripped.replaceAll("\\s+", " ");
  }
}
