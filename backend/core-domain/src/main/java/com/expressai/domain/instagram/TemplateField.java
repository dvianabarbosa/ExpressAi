package com.expressai.domain.instagram;

/** One editable slot on a template artboard. {@code maxChars} is what the artboard can hold
 *  without clipping — measured against the rendered template, not guessed. */
public record TemplateField(String name, int maxChars, boolean required) {

  public TemplateField {
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("template field name must not be blank");
    }
    if (maxChars <= 0) {
      throw new IllegalArgumentException("maxChars must be positive");
    }
  }
}
