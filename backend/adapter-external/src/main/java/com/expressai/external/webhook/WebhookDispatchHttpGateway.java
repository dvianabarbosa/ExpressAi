package com.expressai.external.webhook;

import com.expressai.application.port.out.WebhookDispatchGateway;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** POSTs one signed webhook delivery. Never throws — the dispatcher turns failures into retries. */
@Component
public class WebhookDispatchHttpGateway implements WebhookDispatchGateway {

  private final RestClient client;

  public WebhookDispatchHttpGateway(@Qualifier("webhookDispatchRestClient") RestClient client) {
    this.client = client;
  }

  @Override
  public Result deliver(String url, String body, Map<String, String> headers) {
    try {
      ResponseEntity<Void> response = client.post()
          .uri(url)
          .headers(h -> headers.forEach(h::set))
          .body(body)
          .retrieve()
          .toBodilessEntity();
      return Result.ok(response.getStatusCode().value());
    } catch (RestClientResponseException e) {
      return Result.httpFailure(e.getStatusCode().value());
    } catch (RuntimeException e) {
      String message = e.getMessage();
      return Result.transportFailure(
          message == null ? e.getClass().getSimpleName() : truncate(message));
    }
  }

  private static String truncate(String message) {
    return message.length() > 500 ? message.substring(0, 500) : message;
  }
}
