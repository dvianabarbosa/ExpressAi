package com.expressai.domain.id;

public record DailyOrderPledgeId(String value) {

  public DailyOrderPledgeId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("daily order pledge id must not be blank");
    }
  }

  public static DailyOrderPledgeId of(String value) {
    return new DailyOrderPledgeId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
