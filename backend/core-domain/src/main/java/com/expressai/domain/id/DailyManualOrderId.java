package com.expressai.domain.id;

public record DailyManualOrderId(String value) {

  public DailyManualOrderId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("daily manual order id must not be blank");
    }
  }

  public static DailyManualOrderId of(String value) {
    return new DailyManualOrderId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
