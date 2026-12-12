package com.expressai.web.checkout;

import com.expressai.application.port.out.PaymentRepository;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.id.PaymentId;
import java.net.URI;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Short URL → Stripe Checkout redirect. We hand the customer a fragment-free URL
 * {@code https://<host>/api/checkout/{paymentId}} (stable through LLM rewrites and messaging
 * apps that strip {@code #fragment}); this endpoint 302s to the full Stripe URL.
 *
 * <p>Public — paymentId is a UUID, so the link is unguessable; the Stripe URL itself carries
 * the authenticated fid fragment, so reaching it harmlessly still requires possession of the
 * link.
 *
 * <p>Failure modes (404 fallback to the cancel page):
 * <ul>
 *   <li>Payment not found — link is stale or invalid.
 *   <li>Payment has no stored URL — Payment-Link-path payments don't have one (those should
 *       never reach this endpoint anyway since they're shared as the Stripe URL directly).
 * </ul>
 */
@RestController
@RequestMapping("/api/checkout")
public class CheckoutRedirectController {

  private final PaymentRepository payments;
  private final String fallbackUrl;

  public CheckoutRedirectController(
      PaymentRepository payments, @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.payments = payments;
    this.fallbackUrl = stripTrailing(appBaseUrl) + "/checkout/cancel";
  }

  @GetMapping("/{paymentId}")
  public ResponseEntity<Void> redirect(@PathVariable("paymentId") String paymentId) {
    Optional<Payment> opt = payments.findById(PaymentId.of(paymentId));
    String target =
        opt.flatMap(Payment::stripeCheckoutUrl)
            .filter(s -> !s.isBlank())
            .orElse(fallbackUrl);
    return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(target)).build();
  }

  private static String stripTrailing(String url) {
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }
}
