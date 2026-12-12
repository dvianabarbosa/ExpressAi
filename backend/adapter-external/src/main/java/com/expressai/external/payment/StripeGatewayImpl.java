package com.expressai.external.payment;

import com.expressai.application.port.out.StripeGateway;
import com.expressai.domain.id.StripeAccountId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.model.oauth.TokenResponse;
import com.stripe.net.OAuth;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Stripe-java backed implementation of {@link StripeGateway}.
 *
 * <p>The authorize URL is built locally rather than via {@code OAuth.authorizeUrl(...)} because
 * Stripe's helper performs a side-effecting auth-check we don't need for a redirect.
 *
 * <p>Webhook verification uses {@link Webhook#constructEvent(String, String, String)} to validate
 * the signature in constant time. After verification we re-parse the raw body via Jackson and
 * surface only the fields the application layer needs — this avoids version-coupling against
 * Stripe's typed model classes (their shape moves with the Stripe API version).
 */
@Component
@EnableConfigurationProperties(StripeProperties.class)
public class StripeGatewayImpl implements StripeGateway {

  private static final Logger log = LoggerFactory.getLogger(StripeGatewayImpl.class);
  private static final String OAUTH_AUTHORIZE_BASE = "https://connect.stripe.com/oauth/authorize";

  // Stripe SDK defaults (30s connect / 80s read / 0 retries) are too loose for calls made on the
  // WhatsApp webhook thread. With retries enabled the SDK sends an idempotency key on POSTs, so a
  // retried checkout-session create cannot double-charge.
  private static final int CONNECT_TIMEOUT_MS = 10_000;
  private static final int READ_TIMEOUT_MS = 30_000;
  private static final int MAX_NETWORK_RETRIES = 1;

  private final StripeProperties properties;
  private final ObjectMapper objectMapper;

  public StripeGatewayImpl(StripeProperties properties, ObjectMapper objectMapper) {
    this.properties = properties;
    this.objectMapper = objectMapper;
  }

  @Override
  public String buildConnectAuthorizeUrl(String state, String redirectUri) {
    requireConfigured();
    StringBuilder sb = new StringBuilder(OAUTH_AUTHORIZE_BASE);
    sb.append("?response_type=code");
    sb.append("&client_id=").append(urlEncode(properties.getConnectClientId()));
    sb.append("&scope=read_write");
    sb.append("&state=").append(urlEncode(state));
    sb.append("&redirect_uri=").append(urlEncode(redirectUri));
    return sb.toString();
  }

  @Override
  public OAuthExchangeResult exchangeConnectCode(String code) {
    requireConfigured();
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("grant_type", "authorization_code");
    params.put("code", code);
    RequestOptions opts = opts();
    try {
      TokenResponse response = OAuth.token(params, opts);
      if (response.getStripeUserId() == null || response.getStripeUserId().isBlank()) {
        throw new StripeGatewayException("Stripe OAuth response missing stripe_user_id", null);
      }
      return new OAuthExchangeResult(
          StripeAccountId.of(response.getStripeUserId()),
          response.getScope() == null ? "read_write" : response.getScope(),
          Boolean.TRUE.equals(response.getLivemode()));
    } catch (StripeException e) {
      throw new StripeGatewayException("Stripe OAuth code exchange failed: " + e.getMessage(), e);
    }
  }

  @Override
  public Optional<StripeEvent> verifyAndParseWebhook(String rawBody, String signatureHeader) {
    if (properties.getWebhookSecret().isBlank()) {
      log.warn("[Stripe Webhook] received event but no STRIPE_WEBHOOK_SECRET configured; rejecting");
      return Optional.empty();
    }
    if (rawBody == null || signatureHeader == null) {
      return Optional.empty();
    }
    Event verified;
    try {
      verified = Webhook.constructEvent(rawBody, signatureHeader, properties.getWebhookSecret());
    } catch (SignatureVerificationException e) {
      log.warn("[Stripe Webhook] signature verification failed");
      return Optional.empty();
    }
    // Re-parse the raw body so we lift the data.object out as a generic Map — avoids brittle
    // coupling to Stripe's typed model classes, whose shape tracks the platform API version.
    Map<String, Object> dataObject;
    try {
      JsonNode root = objectMapper.readTree(rawBody);
      JsonNode dataNode = root.path("data").path("object");
      if (dataNode.isMissingNode() || !dataNode.isObject()) {
        dataObject = Map.of();
      } else {
        dataObject = objectMapper.convertValue(dataNode, new TypeReference<>() {});
      }
    } catch (JsonProcessingException e) {
      log.warn("[Stripe Webhook] failed to extract data.object from {}", verified.getId(), e);
      dataObject = new HashMap<>();
    }
    return Optional.of(
        new StripeEvent(
            verified.getId(),
            verified.getType(),
            verified.getAccount(),
            Boolean.TRUE.equals(verified.getLivemode()),
            dataObject));
  }

  @Override
  public CheckoutSessionResult createCheckoutSession(
      StripeAccountId onBehalfOf,
      List<LineItem> lineItems,
      List<String> paymentMethodTypes,
      List<ShippingOption> shippingOptions,
      String clientReferenceId,
      String successUrl,
      String cancelUrl,
      Map<String, String> metadata,
      String locale) {
    requireConfigured();
    if (onBehalfOf == null) {
      throw new StripeGatewayException("onBehalfOf is required", null);
    }
    if (lineItems == null || lineItems.isEmpty()) {
      throw new StripeGatewayException("lineItems must not be empty", null);
    }

    Map<String, Object> params = new LinkedHashMap<>();
    params.put("mode", "payment");
    params.put("client_reference_id", clientReferenceId);
    params.put("success_url", successUrl);
    params.put("cancel_url", cancelUrl);
    // Without an explicit locale Stripe renders in the browser's language — WhatsApp's in-app
    // browser frequently reports English, leaving Spanish customers an English payment page.
    if (locale != null && !locale.isBlank()) {
      params.put("locale", locale);
    }
    // Pinning payment_method_types overrides the dashboard defaults — this is how a bot becomes
    // e.g. Bizum-only regardless of what other methods the connected account has enabled.
    if (paymentMethodTypes != null && !paymentMethodTypes.isEmpty()) {
      params.put("payment_method_types", new ArrayList<>(paymentMethodTypes));
    }
    // Fulfilment choice (pickup vs home delivery) rides as Stripe shipping options; the selected
    // option's amount is added to the session total. Stripe requires address collection whenever
    // shipping options are present — ES only, this is a Spanish local-delivery product.
    if (shippingOptions != null && !shippingOptions.isEmpty()) {
      params.put("shipping_address_collection", Map.of("allowed_countries", List.of("ES")));
      List<Map<String, Object>> rates = new ArrayList<>(shippingOptions.size());
      for (ShippingOption option : shippingOptions) {
        rates.add(Map.of("shipping_rate_data", Map.of(
            "type", "fixed_amount",
            "display_name", option.displayName(),
            "fixed_amount", Map.of(
                "amount", option.amountMinor(),
                "currency", option.currency().toLowerCase()))));
      }
      params.put("shipping_options", rates);
    }

    List<Map<String, Object>> stripeLineItems = new ArrayList<>(lineItems.size());
    for (LineItem item : lineItems) {
      Map<String, Object> entry = new LinkedHashMap<>();
      if (item.dynamicPrice() != null) {
        Map<String, Object> priceData = new LinkedHashMap<>();
        priceData.put("currency", item.dynamicPrice().currency().toLowerCase());
        priceData.put("unit_amount", item.dynamicPrice().unitAmountMinor());
        priceData.put("product_data", Map.of("name", item.dynamicPrice().productName()));
        entry.put("price_data", priceData);
      } else {
        entry.put("price", item.stripePriceId());
      }
      entry.put("quantity", item.quantity());
      stripeLineItems.add(entry);
    }
    params.put("line_items", stripeLineItems);

    if (metadata != null && !metadata.isEmpty()) {
      params.put("metadata", new LinkedHashMap<>(metadata));
    }

    // Stripe-Account header makes the session a "direct charge" on the operator's account —
    // funds settle there directly, application_fee_amount is unset (no platform cut for now).
    RequestOptions opts = opts(onBehalfOf);
    try {
      Session session = Session.create(params, opts);
      return new CheckoutSessionResult(session.getId(), session.getUrl());
    } catch (StripeException e) {
      throw new StripeGatewayException(
          "Stripe Checkout Session creation failed: " + e.getMessage(), e);
    }
  }

  @Override
  public String refundPaymentIntent(StripeAccountId onBehalfOf, String stripePaymentIntentId) {
    requireConfigured();
    if (onBehalfOf == null) {
      throw new StripeGatewayException("onBehalfOf is required", null);
    }
    if (stripePaymentIntentId == null || stripePaymentIntentId.isBlank()) {
      throw new StripeGatewayException("stripePaymentIntentId is required", null);
    }
    RequestOptions opts = opts(onBehalfOf);
    try {
      com.stripe.model.Refund refund = com.stripe.model.Refund.create(
          Map.<String, Object>of("payment_intent", stripePaymentIntentId), opts);
      return refund.getId();
    } catch (StripeException e) {
      throw new StripeGatewayException(
          "Stripe refund failed for " + stripePaymentIntentId + ": " + e.getMessage(), e);
    }
  }

  private RequestOptions opts() {
    return optsBuilder().build();
  }

  private RequestOptions opts(StripeAccountId onBehalfOf) {
    return optsBuilder().setStripeAccount(onBehalfOf.value()).build();
  }

  private RequestOptions.RequestOptionsBuilder optsBuilder() {
    return RequestOptions.builder()
        .setApiKey(properties.getApiKey())
        .setConnectTimeout(CONNECT_TIMEOUT_MS)
        .setReadTimeout(READ_TIMEOUT_MS)
        .setMaxNetworkRetries(MAX_NETWORK_RETRIES);
  }

  private void requireConfigured() {
    if (!properties.isConfigured()) {
      throw new StripeGatewayException(
          "Stripe is not configured; set STRIPE_API_KEY, STRIPE_WEBHOOK_SECRET, "
              + "STRIPE_CONNECT_CLIENT_ID, STRIPE_OAUTH_REDIRECT_URL",
          null);
    }
  }

  private static String urlEncode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
