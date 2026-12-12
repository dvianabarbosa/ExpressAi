package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** Deletes a WhatsApp message template (by name) from the bot's WABA. */
public interface DeleteMessageTemplateUseCase {

  void delete(UserId requesterId, BotId botId, String templateName);
}
