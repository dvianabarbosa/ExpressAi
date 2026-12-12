package com.expressai.application.port.in;

import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.entity.WebhookEndpoint;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.WebhookEndpointId;
import java.util.List;
import java.util.Set;

/** Owner-facing CRUD for a bot's outbound webhook endpoints (dashboard Integrations tab). The
 *  signing secret is returned exactly once — on create and rotate — never on list. */
public interface ManageWebhookEndpointsUseCase {

  List<WebhookEndpoint> list(UserId requesterId, BotId botId);

  /** @return the created endpoint plus its plaintext secret (shown once). */
  Created create(UserId requesterId, BotId botId, String url, Set<WebhookEventType> events);

  WebhookEndpoint update(
      UserId requesterId, BotId botId, WebhookEndpointId endpointId, String url,
      Set<WebhookEventType> events, boolean enabled);

  void delete(UserId requesterId, BotId botId, WebhookEndpointId endpointId);

  /** @return the endpoint's new plaintext secret (shown once). */
  String rotateSecret(UserId requesterId, BotId botId, WebhookEndpointId endpointId);

  /** Enqueues a synthetic test delivery so the owner can verify their receiver + signature. */
  void sendTest(UserId requesterId, BotId botId, WebhookEndpointId endpointId);

  List<WebhookDelivery> listDeliveries(
      UserId requesterId, BotId botId, WebhookEndpointId endpointId, int limit);

  record Created(WebhookEndpoint endpoint, String secret) {}
}
