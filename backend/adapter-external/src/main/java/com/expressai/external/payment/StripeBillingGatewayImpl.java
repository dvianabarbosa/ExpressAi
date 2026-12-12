package com.expressai.external.payment;

import com.expressai.application.port.out.StripeBillingGateway;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Customer;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Stripe-java backed implementation of {@link StripeBillingGateway}, scoped entirely to the
 * dedicated billing account via {@link BillingProperties}. No {@code Stripe-Account} header is ever
 * set, keeping ExpressAi's subscription revenue separate from operators' Connect payments.
 */
@Component
@EnableConfigurationProperties(BillingProperties.class)
public class StripeBillingGatewayImpl implements StripeBillingGateway {

  private static final Logger log = LoggerFactory.getLogger(StripeBillingGatewayImpl.class);

  private final BillingProperties properties;
  private final ObjectMapper objectMapper;

  public StripeBillingGatewayImpl(BillingProperties properties, ObjectMapper objectMapper) {
    this.properties = properties;
    this.objectMapper = objectMapper;
  }

  @Override
  public String createCustomer(String email, String userIdRef) {
    requireApiKey();
    Map<String, Object> params = new LinkedHashMap<>();
    if (email != null && !email.isBlank()) {
      params.put("email", email);
    }
    if (userIdRef != null && !userIdRef.isBlank()) {
      params.put("metadata", Map.of("expressai_user_id", userIdRef));
    }
    try {
      return Customer.create(params, opts()).getId();
    } catch (StripeException e) {
      throw new StripeBillingException("Stripe Customer create failed: " + e.getMessage(), e);
    }
  }

  @Override
  public CheckoutSession createSubscriptionCheckout(
      String customerId,
      String priceId,
      String clientReferenceId,
      String successUrl,
      String cancelUrl,
      String locale,
      String productTag) {
    requireApiKey();
    if (customerId == null || customerId.isBlank()) {
      throw new StripeBillingException("customerId is required", null);
    }
    if (priceId == null || priceId.isBlank()) {
      throw new StripeBillingException("priceId is required", null);
    }
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("mode", "subscription");
    params.put("customer", customerId);
    params.put("client_reference_id", clientReferenceId);
    params.put("success_url", successUrl);
    params.put("cancel_url", cancelUrl);
    if (locale != null && !locale.isBlank()) {
      params.put("locale", locale);
    }
    if (productTag != null && !productTag.isBlank()) {
      params.put("metadata", Map.of("product", productTag));
    }
    // No payment_method_types on purpose — dynamic payment methods (card + Bizum in ES) come from
    // the billing account's dashboard configuration, maximising conversion.
    params.put("line_items", List.of(Map.of("price", priceId, "quantity", 1)));
    try {
      Session session = Session.create(params, opts());
      return new CheckoutSession(session.getId(), session.getUrl());
    } catch (StripeException e) {
      throw new StripeBillingException(
          "Subscription Checkout Session creation failed: " + e.getMessage(), e);
    }
  }

  @Override
  public String createPortalSession(String customerId, String returnUrl) {
    requireApiKey();
    if (customerId == null || customerId.isBlank()) {
      throw new StripeBillingException("customerId is required", null);
    }
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("customer", customerId);
    params.put("return_url", returnUrl);
    try {
      return com.stripe.model.billingportal.Session.create(params, opts()).getUrl();
    } catch (StripeException e) {
      throw new StripeBillingException(
          "Billing Portal session creation failed: " + e.getMessage(), e);
    }
  }

  @Override
  public Optional<BillingEvent> verifyAndParseWebhook(String rawBody, String signatureHeader) {
    if (properties.getWebhookSecret().isBlank()) {
      log.warn("[Billing Webhook] no BILLING_STRIPE_WEBHOOK_SECRET configured; rejecting");
      return Optional.empty();
    }
    if (rawBody == null || signatureHeader == null) {
      return Optional.empty();
    }
    Event verified;
    try {
      verified = Webhook.constructEvent(rawBody, signatureHeader, properties.getWebhookSecret());
    } catch (SignatureVerificationException e) {
      log.warn("[Billing Webhook] signature verification failed");
      return Optional.empty();
    }
    Map<String, Object> dataObject;
    try {
      JsonNode dataNode = objectMapper.readTree(rawBody).path("data").path("object");
      dataObject =
          dataNode.isObject()
              ? objectMapper.convertValue(dataNode, new TypeReference<>() {})
              : Map.of();
    } catch (Exception e) {
      log.warn("[Billing Webhook] failed to extract data.object from {}", verified.getId(), e);
      dataObject = Map.of();
    }
    return Optional.of(new BillingEvent(verified.getId(), verified.getType(), dataObject));
  }

  private RequestOptions opts() {
    // Same rationale as StripeGatewayImpl: the SDK defaults (30s/80s, no retries) are too loose;
    // retries are idempotency-key protected by the SDK.
    return RequestOptions.builder()
        .setApiKey(properties.getApiKey())
        .setConnectTimeout(10_000)
        .setReadTimeout(30_000)
        .setMaxNetworkRetries(1)
        .build();
  }

  private void requireApiKey() {
    if (!properties.isConfigured()) {
      throw new StripeBillingException(
          "Billing Stripe is not configured; set BILLING_STRIPE_API_KEY", null);
    }
  }
}
