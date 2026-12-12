package com.expressai.domain.id;

public record DailyOrderBatchId(String value) {

  public DailyOrderBatchId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("daily order batch id must not be blank");
    }
  }

  public static DailyOrderBatchId of(String value) {
    return new DailyOrderBatchId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
