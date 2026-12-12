package com.expressai.application.port.in;

import com.expressai.domain.enums.Plan;
import com.expressai.domain.id.UserId;

/**
 * Starts a Stripe Checkout (subscription mode) so an account owner can upgrade to a paid plan, and
 * returns the hosted Checkout URL to redirect them to. Only purchasable plans (BASIC, PRO) are
 * accepted; FREE and BUSINESS are rejected.
 */
public interface StartSubscriptionCheckoutUseCase {

  Result start(UserId userId, Plan plan);

  record Result(String checkoutUrl) {}
}
