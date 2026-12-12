package com.expressai.domain.id;

/**
 * Stripe-issued connected account identifier (the {@code acct_...} value returned by Stripe's
 * OAuth or Accounts API). Opaque to us — we never construct one locally; it comes back from
 * Stripe when an operator finishes the Connect onboarding flow.
 */
public record StripeAccountId(String value) {

  public StripeAccountId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("stripe account id must not be blank");
    }
  }

  public static StripeAccountId of(String value) {
    return new StripeAccountId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
