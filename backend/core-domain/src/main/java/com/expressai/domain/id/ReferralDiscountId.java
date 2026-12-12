package com.expressai.domain.id;

public record ReferralDiscountId(String value) {

  public ReferralDiscountId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("referral discount id must not be blank");
    }
  }

  public static ReferralDiscountId of(String value) {
    return new ReferralDiscountId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
