package com.expressai.application.i18n;

import java.text.Normalizer;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Helpers for the batch pre-order "any quantity" flow. WhatsApp templates cap quick-reply buttons
 * at 3, so the fixed buttons (e.g. 1 / 2) can't cover every amount; an "Other amount" button plus
 * free-text number entry fills the gap. Both English and Spanish are recognised.
 */
public final class BatchOrderQuantities {

  private BatchOrderQuantities() {}

  /** Labels that mark a quick-reply button as the "choose another amount" button. Contains-match,
   *  since labels are short and deliberate (e.g. "Otra cantidad", "Other amount"). */
  private static final Set<String> OTHER_AMOUNT_TERMS = Set.of(
      "otra cantidad", "other amount", "otra", "other", "personalizar", "custom", "elegir cantidad");

  /** A bare quantity reply: a number, optionally followed by a portion word ("5", "5 raciones"). */
  private static final Pattern QUANTITY = Pattern.compile(
      "^(\\d{1,3})\\s*(raciones?|racion|porciones?|porcion|platos?|plato|unidades?|unidad)?$");

  /** True when a tapped button's label is the "other amount" button. */
  public static boolean isOtherAmountButtonLabel(String label) {
    String n = stripAccentsLower(label).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    if (n.isEmpty()) return false;
    return OTHER_AMOUNT_TERMS.stream().anyMatch(n::contains);
  }

  /** Parses a free-text quantity reply into a ration count, or null when the message isn't a plain
   *  quantity (those are left to the LLM's {@code record_pledge} tool). */
  public static Integer parseQuantity(String text) {
    String n = stripAccentsLower(text).trim().replaceAll("\\s+", " ");
    Matcher m = QUANTITY.matcher(n);
    if (!m.matches()) {
      return null;
    }
    int q = Integer.parseInt(m.group(1));
    return q >= 1 ? q : null;
  }

  private static String stripAccentsLower(String s) {
    if (s == null) return "";
    return Normalizer.normalize(s.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
  }
}
