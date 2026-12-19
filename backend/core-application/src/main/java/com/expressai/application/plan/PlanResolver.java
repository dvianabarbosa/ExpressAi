package com.expressai.application.plan;

import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.id.UserId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public final class PlanResolver {

  private static final System.Logger LOG = System.getLogger(PlanResolver.class.getName());

  private final SubscriptionRepository subscriptions;
  private final Plan defaultPlan;
  private final List<String> checkoutPlans;
  private final boolean billingConfigured;

  @Autowired
  public PlanResolver(
      SubscriptionRepository subscriptions,
      @Value("${expressai.plans.default-plan:}") String defaultPlanConfig,
      @Value("${expressai.billing.api-key:}") String billingApiKey,
      @Value("${expressai.billing.price-basic:}") String priceBasic,
      @Value("${expressai.billing.price-pro:}") String pricePro) {
    this.subscriptions = Objects.requireNonNull(subscriptions, "subscriptions");
    this.defaultPlan = resolveDefaultPlan(defaultPlanConfig, billingApiKey);
    this.checkoutPlans = resolveCheckoutPlans(billingApiKey, priceBasic, pricePro);
    this.billingConfigured = isBillingConfigured(billingApiKey);
  }

  private PlanResolver(
      SubscriptionRepository subscriptions,
      Plan defaultPlan,
      Collection<String> checkoutPlans,
      boolean billingConfigured) {
    this.subscriptions = Objects.requireNonNull(subscriptions, "subscriptions");
    this.defaultPlan = Objects.requireNonNull(defaultPlan, "defaultPlan");
    this.checkoutPlans = List.copyOf(checkoutPlans != null ? checkoutPlans : List.of());
    this.billingConfigured = billingConfigured;
  }

  public static PlanResolver of(
      SubscriptionRepository subscriptions, Plan defaultPlan, Collection<String> checkoutPlans) {
    return new PlanResolver(subscriptions, defaultPlan, checkoutPlans, false);
  }

  public static PlanResolver of(SubscriptionRepository subscriptions, Plan defaultPlan) {
    return of(subscriptions, defaultPlan, List.of());
  }

  /** Same as {@link #of(SubscriptionRepository, Plan, Collection)}, for an instance whose billing
   *  Stripe key is (or is not) set. */
  public static PlanResolver of(
      SubscriptionRepository subscriptions,
      Plan defaultPlan,
      Collection<String> checkoutPlans,
      boolean billingConfigured) {
    return new PlanResolver(subscriptions, defaultPlan, checkoutPlans, billingConfigured);
  }

  public Plan effectivePlan(UserId userId) {
    return subscriptions
        .findByUserId(userId)
        .map(Subscription::plan)
        .filter(plan -> plan != Plan.FREE)
        .orElse(defaultPlan);
  }

  public Plan defaultPlan() {
    return defaultPlan;
  }

  public List<String> checkoutPlans() {
    return checkoutPlans;
  }

  /** Is the billing Stripe key set? The one test for "this instance sells plans", shared by the
   *  default plan and the AI allowance. */
  public boolean billingConfigured() {
    return billingConfigured;
  }

  private static Plan resolveDefaultPlan(String defaultPlanConfig, String billingApiKey) {
    String raw = defaultPlanConfig == null ? "" : defaultPlanConfig.trim();
    if (!raw.isEmpty()) {
      try {
        Plan plan = Plan.valueOf(raw.toUpperCase(Locale.ROOT));
        LOG.log(
            System.Logger.Level.INFO,
            "[plans] default plan " + plan.name() + " (set by EXPRESSAI_DEFAULT_PLAN)");
        return plan;
      } catch (IllegalArgumentException ex) {
        throw new IllegalStateException(
            "EXPRESSAI_DEFAULT_PLAN must be one of FREE, BASIC, PRO, BUSINESS; got " + raw, ex);
      }
    }
    if (isBillingConfigured(billingApiKey)) {
      LOG.log(System.Logger.Level.INFO, "[plans] default plan FREE (billing configured)");
      return Plan.FREE;
    } else {
      LOG.log(System.Logger.Level.INFO, "[plans] default plan BUSINESS (billing not configured)");
      return Plan.BUSINESS;
    }
  }

  private static boolean isBillingConfigured(String billingApiKey) {
    return billingApiKey != null && !billingApiKey.trim().isEmpty();
  }

  private static List<String> resolveCheckoutPlans(
      String billingApiKey, String priceBasic, String pricePro) {
    if (!isBillingConfigured(billingApiKey)) {
      return List.of();
    }
    List<String> plans = new ArrayList<>();
    if (priceBasic != null && !priceBasic.trim().isEmpty()) {
      plans.add("BASIC");
    }
    if (pricePro != null && !pricePro.trim().isEmpty()) {
      plans.add("PRO");
    }
    return List.copyOf(plans);
  }
}
