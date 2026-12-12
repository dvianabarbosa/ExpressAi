package com.expressai.application.service;

import com.expressai.application.port.out.AiGateway.SellableOption;
import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.AiGateway.ToolResult;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import java.time.Instant;
import java.util.List;

/** The food-ordering prompt contexts and payment tool handlers that
 *  {@link IngestIncomingWhatsappMessageService} grew for WhatsApp, exposed as a seam so the
 *  Instagram ingest can reuse the exact same logic (menu of the day, batch pre-order rules,
 *  Stripe catalog options, and the create_order_checkout / record_pledge tools) without
 *  duplicating it. Implemented by the WhatsApp ingest service — the logic lives there until it
 *  is extracted wholesale. */
public interface FoodOrderingToolkit {

  String buildMenuContext(Bot bot, Instant now, String language);

  String buildBatchPreorderContext(Bot bot, Instant now, String language);

  boolean isStripeReady(Bot bot);

  /** The bot's catalog products for the LLM, read from the Meta product cache;
   *  {@link SellableOption#id()} is the Meta retailer id. */
  List<SellableOption> loadSellableOptions(Bot bot);

  ToolResult handleCreateOrderCheckout(Bot bot, Conversation conversation, ToolCall tc);

  ToolResult handleRecordPledge(Bot bot, Conversation conversation, ToolCall tc);
}
