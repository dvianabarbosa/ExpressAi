package com.expressai.application.port.in;

import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.domain.entity.TemplateButtonAction;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;

/** Lists the templates on the bot's WABA with their current review status, enriched with each
 *  template's per-button action bindings (so the editor can prefill the action dropdowns) and
 *  whether the platform holds a stored copy of its header image (for previews / keep-on-edit). */
public interface ListMessageTemplatesUseCase {

  List<MessageTemplateView> list(UserId requesterId, BotId botId);

  record MessageTemplateView(
      TemplateSummary summary, List<TemplateButtonAction> buttonActions, boolean hasHeaderImage) {}
}
