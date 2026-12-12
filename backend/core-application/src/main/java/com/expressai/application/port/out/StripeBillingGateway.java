package com.expressai.application.port.out;

import java.util.Map;
import java.util.Optional;

/**
 * Outbound port for ExpressAi's OWN SaaS subscription billing, on a dedicated Stripe account that
 * is fully isolated from {@link StripeGateway} (Connect — bot operators' customer payments). There
 * is no {@code Stripe-Account} header here: customers, subscriptions, and charges all live on the
 * platform billing account. Kept as a separate port so the two concerns can never share a key.
 */
public interface StripeBillingGateway {

  /** Creates a Customer on the billing account to bill an account owner. Returns the {@code cus_}. */
  String createCustomer(String email, String userIdRef);

  /**
   * Creates a {@code mode=subscription} Checkout Session. Deliberately omits
   * {@code payment_method_types} so Stripe offers dynamic payment methods (card + Bizum in Spain)
   * from the billing account's dashboard configuration. {@code clientReferenceId} is our UserId.
   * {@code productTag} is stored as session {@code metadata[product]} — both products bill on the
   * same Stripe account, so each deployment's webhook uses the tag to skip the other's checkouts.
   */
  CheckoutSession createSubscriptionCheckout(
      String customerId,
      String priceId,
      String clientReferenceId,
      String successUrl,
      String cancelUrl,
      String locale,
      String productTag);

  /** Opens the Customer (Billing) Portal for self-service plan change / cancel. Returns the URL. */
  String createPortalSession(String customerId, String returnUrl);

  /**
   * Verifies a billing webhook signature against the dedicated billing webhook secret and parses
   * out the event. Empty when verification fails — the caller MUST treat that as a 4xx without
   * consuming the event. Billing events are always platform-scoped (no connected account).
   */
  Optional<BillingEvent> verifyAndParseWebhook(String rawBody, String signatureHeader);

  record CheckoutSession(String sessionId, String url) {}

  /** Minimal projection of a billing webhook event; {@link #data} is the raw {@code data.object}. */
  record BillingEvent(String id, String type, Map<String, Object> data) {}

  class StripeBillingException extends RuntimeException {
    public StripeBillingException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
