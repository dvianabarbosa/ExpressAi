package com.expressai.application.port.out;

import com.expressai.domain.id.StripeAccountId;
import java.util.Map;
import java.util.Optional;

/**
 * Outbound port for Stripe interactions. Kept narrow on purpose: the only Stripe touch-points
 * today are Connect OAuth (start + code exchange) and inbound webhook verification + parsing.
 * Future Price-ID-driven Checkout Session creation will add one more method.
 */
public interface StripeGateway {

  /**
   * Builds the Stripe Connect Standard authorize URL the operator should be sent to. {@code state}
   * is the CSRF token the caller signs/encodes; we surface it verbatim so verification stays at
   * the caller.
   */
  String buildConnectAuthorizeUrl(String state, String redirectUri);

  /**
   * Exchanges an OAuth {@code code} for the operator's connected account id. Throws
   * {@link StripeGatewayException} on any Stripe-side failure; the caller decides whether to
   * surface that to the user or just redirect back to the dashboard.
   */
  OAuthExchangeResult exchangeConnectCode(String code);

  /**
   * Verifies a Stripe webhook signature against the raw body and parses out the bits the
   * application layer cares about. Returns empty when verification fails — the caller MUST treat
   * that as a 4xx without consuming the event.
   */
  Optional<StripeEvent> verifyAndParseWebhook(String rawBody, String signatureHeader);

  /**
   * Creates a Checkout Session on behalf of a connected account. Stripe charges land on the
   * operator's account directly (the {@code Stripe-Account} header). The session carries our
   * {@code client_reference_id} so the webhook handler can resolve it back to the originating
   * {@link com.expressai.domain.entity.Payment}.
   *
   * @param onBehalfOf the operator's connected account
   * @param lineItems  at least one item; each is a Stripe Price ID + quantity, or an inline
   *                   dynamic price (see {@link LineItem#ofDynamicPrice})
   * @param paymentMethodTypes Stripe payment method types the session is restricted to (e.g.
   *                           ["bizum"]); null/empty leaves Stripe's dashboard defaults in charge
   * @param shippingOptions fulfilment choices shown on the Stripe page (e.g. pickup 0 € / home
   *                        delivery 2 €) — the customer picks one and its amount is added to the
   *                        total. Null/empty = no choice, no address collection
   * @param clientReferenceId our {@link com.expressai.domain.id.PaymentId} value (≤ 200 chars
   *                          per Stripe's docs)
   * @param successUrl absolute URL Stripe redirects to after a successful payment
   * @param cancelUrl  absolute URL Stripe redirects to if the customer abandons
   * @param metadata   arbitrary key/value pairs Stripe echoes back in the webhook event
   * @param locale     IETF tag for the Checkout page language (e.g. "es"); null/blank lets Stripe
   *                   auto-detect from the browser — which inside WhatsApp's in-app browser often
   *                   lands on English, so bots pass their own language
   */
  CheckoutSessionResult createCheckoutSession(
      StripeAccountId onBehalfOf,
      java.util.List<LineItem> lineItems,
      java.util.List<String> paymentMethodTypes,
      java.util.List<ShippingOption> shippingOptions,
      String clientReferenceId,
      String successUrl,
      String cancelUrl,
      Map<String, String> metadata,
      String locale);

  /**
   * Refunds the FULL charge behind a payment intent on the operator's connected account. Used
   * when a pay-first batch day is cancelled (minimum not reached, owner chose not to cook) —
   * every completed prepayment for that day is returned. Returns the Stripe refund id. Bizum
   * refunds are asynchronous on Stripe's side (up to a few minutes) but the API call itself is
   * synchronous. Throws {@link StripeGatewayException} on any Stripe-side failure.
   */
  String refundPaymentIntent(StripeAccountId onBehalfOf, String stripePaymentIntentId);

  /** One line in the Stripe Checkout Session: either a pre-registered Stripe Price + quantity, or
   *  an inline {@link DynamicPrice} (Stripe {@code price_data}) for items that have no registered
   *  Price — e.g. the batch pre-order "ración del día", whose dish rotates daily. Exactly one of
   *  the two pricing modes is set; use the factories. */
  record LineItem(String stripePriceId, DynamicPrice dynamicPrice, long quantity) {

    public LineItem {
      boolean hasPrice = stripePriceId != null && !stripePriceId.isBlank();
      if (hasPrice == (dynamicPrice != null)) {
        throw new IllegalArgumentException(
            "exactly one of stripePriceId or dynamicPrice must be set");
      }
      if (quantity <= 0) {
        throw new IllegalArgumentException("quantity must be positive");
      }
    }

    public static LineItem ofPrice(String stripePriceId, long quantity) {
      return new LineItem(stripePriceId, null, quantity);
    }

    public static LineItem ofDynamicPrice(DynamicPrice dynamicPrice, long quantity) {
      return new LineItem(null, dynamicPrice, quantity);
    }
  }

  /** One selectable fulfilment choice on the Checkout page (Stripe {@code shipping_rate_data}):
   *  {@code amountMinor} may be 0 (e.g. free pickup). The first option is preselected. */
  record ShippingOption(String displayName, long amountMinor, String currency) {

    public ShippingOption {
      if (displayName == null || displayName.isBlank()) {
        throw new IllegalArgumentException("displayName must not be blank");
      }
      if (amountMinor < 0) {
        throw new IllegalArgumentException("amountMinor must be >= 0");
      }
      if (currency == null || currency.length() != 3) {
        throw new IllegalArgumentException("currency must be a 3-letter ISO code");
      }
    }
  }

  /** Inline price for a checkout line (Stripe {@code price_data}): amount in minor units of
   *  {@code currency}, displayed under {@code productName}. */
  record DynamicPrice(String currency, long unitAmountMinor, String productName) {

    public DynamicPrice {
      if (currency == null || currency.length() != 3) {
        throw new IllegalArgumentException("currency must be a 3-letter ISO code");
      }
      if (unitAmountMinor <= 0) {
        throw new IllegalArgumentException("unitAmountMinor must be positive");
      }
      if (productName == null || productName.isBlank()) {
        throw new IllegalArgumentException("productName must not be blank");
      }
    }
  }

  /** Identifying bits of the created Checkout Session — the {@link #url} is what we send to the
   *  customer, the {@link #sessionId} is persisted on the {@code Payment} row so the webhook
   *  delivery has a stable join. */
  record CheckoutSessionResult(String sessionId, String url) {}

  /** OAuth code-exchange result. We retain only the fields we persist; the access/refresh tokens
   *  Stripe returns aren't needed because Connect Standard lets us act on behalf of the account
   *  using the platform secret + {@code Stripe-Account} header. */
  record OAuthExchangeResult(StripeAccountId stripeAccountId, String scope, boolean livemode) {}

  /** Minimal event projection. {@link #data} is the raw {@code event.data.object} as parsed
   *  JSON (strings → strings, numbers → Number, nested objects → Map). Handlers cast the few
   *  fields they need; we deliberately don't model every event type up front. */
  record StripeEvent(
      String id,
      String type,
      String account,
      boolean livemode,
      Map<String, Object> data) {}

  /** Thrown for any Stripe SDK error during OAuth or API calls. Webhook signature failures use
   *  the empty-Optional channel instead, since they're an expected outcome, not an error. */
  class StripeGatewayException extends RuntimeException {
    public StripeGatewayException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
