package com.expressai.domain.entity;

import com.expressai.domain.enums.ButtonActionType;
import com.expressai.domain.id.BotId;
import java.util.Objects;

/**
 * A binding of one template quick-reply button (by index) to the action it fires when tapped. Keyed
 * by {@code (botId, templateName)} because the send paths reference templates by name. {@code param}
 * carries the action's argument — currently the fixed pledge quantity for {@link ButtonActionType#PLEDGE},
 * null otherwise.
 */
public record TemplateButtonAction(
    BotId botId, String templateName, int buttonIndex, ButtonActionType type, Integer param) {

  public TemplateButtonAction {
    Objects.requireNonNull(botId, "botId");
    if (templateName == null || templateName.isBlank()) {
      throw new IllegalArgumentException("templateName must not be blank");
    }
    if (buttonIndex < 0) {
      throw new IllegalArgumentException("buttonIndex must be >= 0");
    }
    Objects.requireNonNull(type, "type");
    if (type == ButtonActionType.PLEDGE && (param == null || param < 1)) {
      throw new IllegalArgumentException("PLEDGE action requires a positive quantity param");
    }
  }
}
