package com.expressai.domain.id;

/**
 * Identity of a payment attempt. Doubles as the {@code client_reference_id} sent to Stripe so
 * the webhook handler can resolve the originating conversation in O(1) on
 * {@code checkout.session.completed}.
 */
public record PaymentId(String value) {

  public PaymentId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("payment id must not be blank");
    }
  }

  public static PaymentId of(String value) {
    return new PaymentId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
