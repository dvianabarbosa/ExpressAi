package com.expressai.web.webhook;

import com.expressai.application.port.in.HandleStripeSubscriptionWebhookUseCase;
import com.expressai.application.port.in.HandleStripeSubscriptionWebhookUseCase.Outcome;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Receives webhook deliveries from the dedicated SaaS-billing Stripe account. Separate endpoint and
 * signing secret from the Connect webhook ({@code /api/webhooks/stripe}), so the two accounts stay
 * isolated. The raw body is passed verbatim so the HMAC signature check succeeds.
 */
@RestController
@RequestMapping("/api/webhooks/stripe/billing")
public class StripeSubscriptionWebhookController {

  private final HandleStripeSubscriptionWebhookUseCase handler;

  public StripeSubscriptionWebhookController(HandleStripeSubscriptionWebhookUseCase handler) {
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
