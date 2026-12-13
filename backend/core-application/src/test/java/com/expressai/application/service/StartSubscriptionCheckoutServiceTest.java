package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.StartSubscriptionCheckoutUseCase.Result;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.StripeBillingGateway;
import com.expressai.application.port.out.StripeBillingGateway.CheckoutSession;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StartSubscriptionCheckoutServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-29T10:00:00Z");
  private static final UserId USER = UserId.of("u-1");

  @Mock private UserRepository users;
  @Mock private SubscriptionRepository subscriptions;
  @Mock private StripeBillingGateway billing;
  @Mock private Clock clock;

  private StartSubscriptionCheckoutService service() {
    return new StartSubscriptionCheckoutService(
        users, subscriptions, billing, clock, new ProductFlavorPolicy("EXPRESSAI"),
        "price_basic", "price_pro", "https://app.example.com/");
  }

  @Test
  void createsCustomerAndReturnsCheckoutUrlForPro() {
    when(clock.now()).thenReturn(NOW);
    when(users.findById(USER))
        .thenReturn(Optional.of(User.newSignup(USER, Email.of("owner@example.com"), NOW)));
    when(subscriptions.findByUserId(USER)).thenReturn(Optional.empty());
    when(billing.createCustomer("owner@example.com", "u-1")).thenReturn("cus_123");
    when(billing.createSubscriptionCheckout(
            eq("cus_123"), eq("price_pro"), eq("u-1"), anyString(), anyString(), isNull(),
            eq("EXPRESSAI")))
        .thenReturn(new CheckoutSession("cs_1", "https://checkout.stripe.test/cs_1"));

    Result result = service().start(USER, Plan.PRO);

    assertThat(result.checkoutUrl()).isEqualTo("https://checkout.stripe.test/cs_1");
    verify(subscriptions).save(any(Subscription.class));
  }

  @Test
  void rejectsNonPurchasablePlan() {
    assertThatThrownBy(() -> service().start(USER, Plan.FREE))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(billing, users, subscriptions);
  }

  @Test
  void throwsAndNeverSavesSubscriptionWhenNoPricesConfigured() {
    StartSubscriptionCheckoutService unconfiguredService =
        new StartSubscriptionCheckoutService(
            users, subscriptions, billing, clock, new ProductFlavorPolicy("EXPRESSAI"),
            "", "", "https://app.example.com/");

    assertThatThrownBy(() -> unconfiguredService.start(USER, Plan.BASIC))
        .isInstanceOf(IllegalArgumentException.class);

    verify(subscriptions, never()).save(any(Subscription.class));
    verifyNoInteractions(billing, users);
  }
}
