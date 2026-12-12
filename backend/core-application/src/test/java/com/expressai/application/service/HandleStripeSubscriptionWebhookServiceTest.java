package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.HandleStripeSubscriptionWebhookUseCase.Outcome;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.StripeBillingGateway;
import com.expressai.application.port.out.StripeBillingGateway.BillingEvent;
import com.expressai.application.port.out.StripeWebhookEventRepository;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.SubscriptionStatus;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HandleStripeSubscriptionWebhookServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-29T10:00:00Z");
  private static final UserId USER = UserId.of("u-1");

  @Mock private StripeBillingGateway billing;
  @Mock private StripeWebhookEventRepository events;
  @Mock private SubscriptionRepository subscriptions;
  @Mock private Clock clock;

  private HandleStripeSubscriptionWebhookService service() {
    return service("EXPRESSAI");
  }

  private HandleStripeSubscriptionWebhookService service(String flavor) {
    return new HandleStripeSubscriptionWebhookService(
        billing, events, subscriptions, clock, new ProductFlavorPolicy(flavor),
        "price_basic", "price_pro");
  }

  private Subscription customerLinkedSubscription() {
    Subscription sub = Subscription.free(USER, NOW);
    sub.linkStripe("cus_1", null, null, NOW);
    return sub;
  }

  @Test
  void subscriptionUpdatedActivatesProPlan() {
    when(clock.now()).thenReturn(NOW);
    when(events.recordReceived(anyString(), anyString(), any())).thenReturn(true);
    Map<String, Object> data =
        Map.of(
            "id", "sub_1",
            "customer", "cus_1",
            "status", "active",
            "cancel_at_period_end", false,
            "current_period_end", 1_800_000_000L,
            "items", Map.of("data", List.of(Map.of("price", Map.of("id", "price_pro")))));
    when(billing.verifyAndParseWebhook(anyString(), anyString()))
        .thenReturn(Optional.of(new BillingEvent("evt_1", "customer.subscription.updated", data)));
    when(subscriptions.findByStripeCustomerId("cus_1"))
        .thenReturn(Optional.of(customerLinkedSubscription()));

    Outcome outcome = service().handle("body", "sig");

    assertThat(outcome).isEqualTo(Outcome.ACCEPTED);
    ArgumentCaptor<Subscription> saved = ArgumentCaptor.forClass(Subscription.class);
    verify(subscriptions).save(saved.capture());
    assertThat(saved.getValue().plan()).isEqualTo(Plan.PRO);
    assertThat(saved.getValue().status()).isEqualTo(SubscriptionStatus.ACTIVE);
    assertThat(saved.getValue().stripeSubscriptionId()).contains("sub_1");
  }

  @Test
  void subscriptionDeletedDowngradesToFree() {
    when(clock.now()).thenReturn(NOW);
    when(events.recordReceived(anyString(), anyString(), any())).thenReturn(true);
    Map<String, Object> data = Map.of("id", "sub_1", "customer", "cus_1");
    when(billing.verifyAndParseWebhook(anyString(), anyString()))
        .thenReturn(Optional.of(new BillingEvent("evt_2", "customer.subscription.deleted", data)));
    when(subscriptions.findByStripeCustomerId("cus_1"))
        .thenReturn(Optional.of(customerLinkedSubscription()));

    service().handle("body", "sig");

    ArgumentCaptor<Subscription> saved = ArgumentCaptor.forClass(Subscription.class);
    verify(subscriptions).save(saved.capture());
    assertThat(saved.getValue().plan()).isEqualTo(Plan.FREE);
    assertThat(saved.getValue().status()).isEqualTo(SubscriptionStatus.CANCELED);
  }

  @Test
  void rejectsUnverifiedSignature() {
    when(billing.verifyAndParseWebhook(anyString(), anyString())).thenReturn(Optional.empty());
    assertThat(service().handle("body", "bad")).isEqualTo(Outcome.REJECTED);
  }

  // Both products bill on one Stripe account; every endpoint receives every event, so each
  // deployment must only ingest checkouts tagged (metadata.product) for its own flavor.

  private BillingEvent checkoutCompleted(Map<String, Object> extra) {
    Map<String, Object> data = new java.util.HashMap<>(Map.of(
        "mode", "subscription",
        "client_reference_id", "u-1",
        "customer", "cus_1",
        "subscription", "sub_1"));
    data.putAll(extra);
    return new BillingEvent("evt_3", "checkout.session.completed", data);
  }

  @Test
  void checkoutCompleted_ignoresOtherProductsSessions() {
    when(clock.now()).thenReturn(NOW);
    when(events.recordReceived(anyString(), anyString(), any())).thenReturn(true);
    when(billing.verifyAndParseWebhook(anyString(), anyString()))
        .thenReturn(Optional.of(checkoutCompleted(Map.of("metadata", Map.of("product", "HR")))));

    assertThat(service().handle("body", "sig")).isEqualTo(Outcome.ACCEPTED);

    verify(subscriptions, org.mockito.Mockito.never()).save(any());
  }

  @Test
  void checkoutCompleted_hrFlavorIgnoresUntaggedLegacySessions() {
    when(clock.now()).thenReturn(NOW);
    when(events.recordReceived(anyString(), anyString(), any())).thenReturn(true);
    when(billing.verifyAndParseWebhook(anyString(), anyString()))
        .thenReturn(Optional.of(checkoutCompleted(Map.of())));

    assertThat(service("HR").handle("body", "sig")).isEqualTo(Outcome.ACCEPTED);

    verify(subscriptions, org.mockito.Mockito.never()).save(any());
  }

  @Test
  void checkoutCompleted_processesOwnProductsSessions() {
    when(clock.now()).thenReturn(NOW);
    when(events.recordReceived(anyString(), anyString(), any())).thenReturn(true);
    when(billing.verifyAndParseWebhook(anyString(), anyString()))
        .thenReturn(Optional.of(checkoutCompleted(Map.of("metadata", Map.of("product", "HR")))));
    when(subscriptions.findByUserId(USER)).thenReturn(Optional.of(Subscription.free(USER, NOW)));

    assertThat(service("HR").handle("body", "sig")).isEqualTo(Outcome.ACCEPTED);

    ArgumentCaptor<Subscription> saved = ArgumentCaptor.forClass(Subscription.class);
    verify(subscriptions).save(saved.capture());
    assertThat(saved.getValue().stripeCustomerId()).contains("cus_1");
  }
}
