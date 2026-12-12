package com.expressai.web.webhook;

import com.expressai.application.port.in.HandleStripeWebhookEventUseCase;
import com.expressai.application.port.in.HandleStripeWebhookEventUseCase.Outcome;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Receives Stripe Connect webhook deliveries. The raw body is passed verbatim to the use case so
 * the underlying signature check (HMAC-SHA256 against the exact bytes Stripe signed) succeeds —
 * any reformatting or re-serialization would break it.
 *
 * <p>Returns 200 on ACCEPTED (so Stripe stops retrying, including for events we don't handle but
 * for which signature passed); 400 on REJECTED so a misconfigured webhook or replay attempt is
 * visible in the Stripe dashboard.
 */
@RestController
@RequestMapping("/api/webhooks/stripe")
public class StripeWebhookController {

  private final HandleStripeWebhookEventUseCase handler;

  public StripeWebhookController(HandleStripeWebhookEventUseCase handler) {
    this.handler = handler;
  }

  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public Map<String, Boolean> handle(
      @RequestHeader(value = "Stripe-Signature", required = false) String signatureHeader,
      @RequestBody String rawBody,
      HttpServletResponse response) {
    Outcome outcome = handler.handle(rawBody, signatureHeader);
    if (outcome == Outcome.REJECTED) {
      response.setStatus(400);
      return Map.of("ok", false);
    }
    return Map.of("ok", true);
  }
}
