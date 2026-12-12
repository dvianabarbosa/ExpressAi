package com.expressai.domain.valuetype;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * One question of a bot's WhatsApp Flow survey. The platform renders it as the matching Flow
 * component: {@link Type#TEXT} → a free-text area, {@link Type#SINGLE_CHOICE} → radio buttons,
 * {@link Type#MULTI_CHOICE} → checkboxes.
 *
 * <p>{@link #fieldName()} derives the Flow form-field identifier from the label (lowercase ASCII
 * slug), so the answers that come back in the {@code nfm_reply} keep the question wording and the
 * existing webhook formatter renders them as readable {@code Label: value} lines.
 */
public record SurveyQuestion(String label, Type type, boolean required, List<String> options) {

  public enum Type {
    TEXT,
    SINGLE_CHOICE,
    MULTI_CHOICE
  }

  /** WhatsApp renders choice options as radio/checkbox rows with a ~30-char title budget. */
  public static final int MAX_OPTION_LENGTH = 30;
  public static final int MAX_OPTIONS = 20;
  public static final int MAX_LABEL_LENGTH = 80;

  public SurveyQuestion {
    if (label == null || label.isBlank()) {
      throw new IllegalArgumentException("question label must not be blank");
    }
    label = label.trim();
    if (label.length() > MAX_LABEL_LENGTH) {
      throw new IllegalArgumentException(
          "question label must be at most " + MAX_LABEL_LENGTH + " characters");
    }
    if (type == null) {
      throw new IllegalArgumentException("question type must not be null");
    }
    options = options == null ? List.of() : options.stream().map(String::trim).toList();
    if (type == Type.TEXT) {
      if (!options.isEmpty()) {
        throw new IllegalArgumentException("a TEXT question takes no options");
      }
    } else {
      if (options.size() < 2) {
        throw new IllegalArgumentException("a choice question needs at least 2 options");
      }
      if (options.size() > MAX_OPTIONS) {
        throw new IllegalArgumentException("a choice question allows at most " + MAX_OPTIONS + " options");
      }
      for (String option : options) {
        if (option.isBlank()) {
          throw new IllegalArgumentException("options must not be blank");
        }
        if (option.length() > MAX_OPTION_LENGTH) {
          throw new IllegalArgumentException(
              "options must be at most " + MAX_OPTION_LENGTH + " characters: " + option);
        }
      }
    }
  }

  /** The Flow form-field identifier for this question: an ASCII slug of the label ("¿Cómo valoras
   *  el servicio?" → "como_valoras_el_servicio"), prefixed when it would start with a digit. */
  public String fieldName() {
    return slug(label);
  }

  /** Stable id for one choice option (same slug rules); the id is what WhatsApp echoes back as the
   *  answer, so keeping it derived from the option text keeps responses human-readable. */
  public static String optionId(String option) {
    return slug(option);
  }

  private static String slug(String text) {
    String ascii = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replaceAll("\\p{M}+", "")
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^a-z0-9]+", "_")
        .replaceAll("^_+|_+$", "");
    if (ascii.isEmpty()) {
      ascii = "q";
    }
    if (Character.isDigit(ascii.charAt(0))) {
      ascii = "q_" + ascii;
    }
    return ascii.length() > 40 ? ascii.substring(0, 40) : ascii;
  }
}
