package com.expressai.domain.enums;

/** Lifecycle status of an account's subscription, driven by Stripe in Phase B. */
public enum SubscriptionStatus {
  ACTIVE,
  PAST_DUE,
  CANCELED
}
