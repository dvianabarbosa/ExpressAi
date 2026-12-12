package com.expressai.application.port.out;

import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.domain.id.BotId;
import java.util.List;

/** Stores the per-button action bindings for a bot's templates, keyed by {@code (botId, templateName)}. */
public interface TemplateButtonActionRepository {

  /** Bindings for one template, in button-index order. Empty when none are configured. */
  List<TemplateButtonAction> findByBotIdAndTemplateName(BotId botId, String templateName);

  /** Replaces the full set of bindings for a template (delete existing, insert the given ones). */
  void replaceForTemplate(BotId botId, String templateName, List<TemplateButtonAction> actions);
}
