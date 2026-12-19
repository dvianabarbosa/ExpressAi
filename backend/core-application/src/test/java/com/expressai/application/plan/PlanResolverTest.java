package com.expressai.application.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.SubscriptionStatus;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PlanResolverTest {

  private static final UserId USER = UserId.of("u-test-1");
  private static final Instant NOW = Instant.parse("2026-04-26T12:00:00Z");

  @Mock private SubscriptionRepository subscriptions;

  @Nested
  class EffectivePlan {

    @ParameterizedTest
    @EnumSource(value = Plan.class, names = {"FREE", "BASIC"})
    void returnsDefaultPlanWhenNoSubscriptionRow(Plan defaultPlan) {
      when(subscriptions.findByUserId(USER)).thenReturn(Optional.empty());
      PlanResolver resolver = PlanResolver.of(subscriptions, defaultPlan);

      assertThat(resolver.effectivePlan(USER)).isEqualTo(defaultPlan);
    }

    @ParameterizedTest
    @EnumSource(value = Plan.class, names = {"FREE", "BASIC"})
    void returnsDefaultPlanWhenActiveFreeRow(Plan defaultPlan) {
      when(subscriptions.findByUserId(USER))
          .thenReturn(Optional.of(Subscription.free(USER, NOW)));
      PlanResolver resolver = PlanResolver.of(subscriptions, defaultPlan);

      assertThat(resolver.effectivePlan(USER)).isEqualTo(defaultPlan);
    }

    @ParameterizedTest
    @EnumSource(value = Plan.class, names = {"FREE", "BASIC"})
    void returnsDefaultPlanWhenCanceledFreeRow(Plan defaultPlan) {
      when(subscriptions.findByUserId(USER))
          .thenReturn(
              Optional.of(
                  Subscription.rehydrate(
                      USER,
                      Plan.FREE,
                      SubscriptionStatus.CANCELED,
                      "cus_123",
                      "sub_123",
                      NOW,
                      false,
                      NOW,
                      NOW)));
      PlanResolver resolver = PlanResolver.of(subscriptions, defaultPlan);

      assertThat(resolver.effectivePlan(USER)).isEqualTo(defaultPlan);
    }

    @ParameterizedTest
    @EnumSource(value = Plan.class, names = {"FREE", "BASIC"})
    void returnsProWhenActiveProRow(Plan defaultPlan) {
      when(subscriptions.findByUserId(USER))
          .thenReturn(
              Optional.of(
                  Subscription.rehydrate(
                      USER,
                      Plan.PRO,
                      SubscriptionStatus.ACTIVE,
                      "cus_123",
                      "sub_123",
                      NOW,
                      false,
                      NOW,
                      NOW)));
      PlanResolver resolver = PlanResolver.of(subscriptions, defaultPlan);

      assertThat(resolver.effectivePlan(USER)).isEqualTo(Plan.PRO);
    }

    @ParameterizedTest
    @EnumSource(value = Plan.class, names = {"FREE", "BASIC"})
    void returnsBusinessWhenManualBusinessRow(Plan defaultPlan) {
      when(subscriptions.findByUserId(USER))
          .thenReturn(
              Optional.of(
                  Subscription.rehydrate(
                      USER,
                      Plan.BUSINESS,
                      SubscriptionStatus.ACTIVE,
                      null,
                      null,
                      null,
                      false,
                      NOW,
                      NOW)));
      PlanResolver resolver = PlanResolver.of(subscriptions, defaultPlan);

      assertThat(resolver.effectivePlan(USER)).isEqualTo(Plan.BUSINESS);
    }
  }

  @Nested
  class DefaultResolution {

    @Test
    void defaultsToBusinessWhenUnsetAndBillingNotConfigured() {
      PlanResolver resolver = new PlanResolver(subscriptions, "", "", "", "");
      assertThat(resolver.defaultPlan()).isEqualTo(Plan.BUSINESS);
    }

    @Test
    void defaultsToBusinessWhenNullConfigAndBillingNotConfigured() {
      PlanResolver resolver = new PlanResolver(subscriptions, null, null, null, null);
      assertThat(resolver.defaultPlan()).isEqualTo(Plan.BUSINESS);
    }

    @Test
    void defaultsToFreeWhenUnsetAndBillingConfigured() {
      PlanResolver resolver =
          new PlanResolver(subscriptions, "", "sk_test_123", "price_basic", "price_pro");
      assertThat(resolver.defaultPlan()).isEqualTo(Plan.FREE);
    }

    @Test
    void respectsExplicitSettingCaseInsensitiveAndTrimmed() {
      PlanResolver resolver = new PlanResolver(subscriptions, "  pro  ", "", "", "");
      assertThat(resolver.defaultPlan()).isEqualTo(Plan.PRO);
    }

    @Test
    void throwsIllegalStateExceptionOnUnknownPlanNamingSettingAndValidValues() {
      assertThatThrownBy(() -> new PlanResolver(subscriptions, "PREMIUM", "", "", ""))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("EXPRESSAI_DEFAULT_PLAN")
          .hasMessageContaining("FREE")
          .hasMessageContaining("BASIC")
          .hasMessageContaining("PRO")
          .hasMessageContaining("BUSINESS");
    }

    @Test
    void reportsBillingConfiguredOnlyWhenTheStripeKeyIsSet() {
      assertThat(new PlanResolver(subscriptions, "", "", "", "").billingConfigured()).isFalse();
      assertThat(new PlanResolver(subscriptions, null, null, null, null).billingConfigured())
          .isFalse();
      assertThat(new PlanResolver(subscriptions, "", "sk_test_123", "price_basic", "price_pro")
          .billingConfigured()).isTrue();
    }
  }

  @Nested
  class CheckoutPlans {

    @Test
    void emptyWithoutApiKeyEvenIfPricesConfigured() {
      PlanResolver resolver = new PlanResolver(subscriptions, "", "", "price_basic", "price_pro");
      assertThat(resolver.checkoutPlans()).isEmpty();
    }

    @Test
    void listsConfiguredPricesWhenApiKeyPresent() {
      PlanResolver resolver =
          new PlanResolver(subscriptions, "", "sk_test_123", "price_basic", "price_pro");
      assertThat(resolver.checkoutPlans()).containsExactly("BASIC", "PRO");
    }

    @Test
    void listsOnlyBasicWhenProPriceBlank() {
      PlanResolver resolver =
          new PlanResolver(subscriptions, "", "sk_test_123", "price_basic", "   ");
      assertThat(resolver.checkoutPlans()).containsExactly("BASIC");
    }

    @Test
    void listsOnlyProWhenBasicPriceBlank() {
      PlanResolver resolver =
          new PlanResolver(subscriptions, "", "sk_test_123", "", "price_pro");
      assertThat(resolver.checkoutPlans()).containsExactly("PRO");
    }

    @Test
    void emptyWhenApiKeyPresentButNoPrices() {
      PlanResolver resolver = new PlanResolver(subscriptions, "", "sk_test_123", "", "");
      assertThat(resolver.checkoutPlans()).isEmpty();
    }

    @Test
    void customCheckoutPlansFromFactory() {
      PlanResolver resolver =
          PlanResolver.of(subscriptions, Plan.FREE, List.of("BASIC", "PRO"));
      assertThat(resolver.checkoutPlans()).containsExactly("BASIC", "PRO");
    }
  }
}
