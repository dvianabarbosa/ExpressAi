package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Read side of the public REST API ({@code /api/v1}). Resources are returned as wire-format maps
 * (snake_case, same vocabulary as webhook payloads) so controllers stay thin. Every call
 * requires the bot to hold the INTEGRATIONS capability.
 */
public interface PublicApiQueryUseCase {

  Page listCustomers(BotId botId, int offset, int limit);

  Optional<Map<String, Object>> getCustomer(BotId botId, ConversationId customerId);

  /** @param status optional lowercase order-status filter ({@code paid} = COMPLETED), null = all. */
  Page listOrders(BotId botId, String status, int offset, int limit);

  Page listAppointments(BotId botId, int offset, int limit);

  Page listProducts(BotId botId, int offset, int limit);

  /** Offset-paginated envelope: {@code {data, has_more, offset, limit}} on the wire. */
  record Page(List<Map<String, Object>> data, boolean hasMore, int offset, int limit) {}
}
