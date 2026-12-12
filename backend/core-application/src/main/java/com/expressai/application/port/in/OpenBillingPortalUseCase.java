package com.expressai.application.port.in;

import com.expressai.domain.id.UserId;

/**
 * Opens a Stripe Billing (Customer) Portal session so an account owner can manage their payment
 * method, change plan, or cancel. Requires an existing Stripe customer (i.e. the account has been
 * through checkout at least once).
 */
public interface OpenBillingPortalUseCase {

  Result open(UserId userId);

  record Result(String portalUrl) {}
}
