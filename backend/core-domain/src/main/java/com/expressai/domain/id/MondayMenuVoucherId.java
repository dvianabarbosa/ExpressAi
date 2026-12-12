package com.expressai.domain.id;

public record MondayMenuVoucherId(String value) {

  public MondayMenuVoucherId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("monday menu voucher id must not be blank");
    }
  }

  public static MondayMenuVoucherId of(String value) {
    return new MondayMenuVoucherId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
