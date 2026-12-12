package com.expressai.domain.id;

public record ReferralId(String value) {

  public ReferralId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("referral id must not be blank");
    }
  }

  public static ReferralId of(String value) {
    return new ReferralId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
