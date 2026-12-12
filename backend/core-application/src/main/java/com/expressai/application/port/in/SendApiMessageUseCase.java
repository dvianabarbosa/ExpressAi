package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.util.Map;

/** Write side of the public REST API: send a free-form text message to one of the bot's
 *  customers. Subject to the WhatsApp 24h customer-service window — outside it the call fails
 *  with {@code outside_messaging_window} (template sends are v2). */
public interface SendApiMessageUseCase {

  /** @return the created message as a wire-format map ({@code id, customer_id, text, created_at}). */
  Map<String, Object> send(BotId botId, ConversationId customerId, String text);
}
