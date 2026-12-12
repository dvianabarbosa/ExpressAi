package com.expressai.application.port.out;

import com.expressai.domain.entity.TemplateHeaderImage;
import com.expressai.domain.id.BotId;
import java.util.Optional;

/** Stores the header-image binding for a bot's templates, keyed by {@code (botId, templateName)}.
 *  At most one image per template (WhatsApp templates have a single header). */
public interface TemplateHeaderImageRepository {

  Optional<TemplateHeaderImage> findByBotIdAndTemplateName(BotId botId, String templateName);

  /** Inserts or replaces the template's header image binding. */
  void put(TemplateHeaderImage image);

  /** Removes the binding (no-op when none exists). */
  void deleteByBotIdAndTemplateName(BotId botId, String templateName);
}
