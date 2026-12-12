package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import java.util.Objects;

/**
 * The image bound to a template's IMAGE header, keyed by {@code (botId, templateName)} like
 * {@link TemplateButtonAction}. Meta does not echo the header image back when listing templates —
 * only the creation-time example handle, which is not re-downloadable — so the platform keeps its
 * own copy in object storage ({@code storageKey}) and re-supplies it on every send (WhatsApp
 * requires the header image as a per-send parameter) and on every edit (which needs a fresh
 * upload handle).
 */
public record TemplateHeaderImage(
    BotId botId, String templateName, String storageKey, String mimeType) {

  public TemplateHeaderImage {
    Objects.requireNonNull(botId, "botId");
    if (templateName == null || templateName.isBlank()) {
      throw new IllegalArgumentException("templateName must not be blank");
    }
    if (storageKey == null || storageKey.isBlank()) {
      throw new IllegalArgumentException("storageKey must not be blank");
    }
    if (mimeType == null || mimeType.isBlank()) {
      throw new IllegalArgumentException("mimeType must not be blank");
    }
  }
}
