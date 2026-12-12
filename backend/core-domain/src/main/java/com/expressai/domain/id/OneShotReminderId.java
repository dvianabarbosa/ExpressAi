package com.expressai.domain.id;

public record OneShotReminderId(String value) {

  public OneShotReminderId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("one-shot reminder id must not be blank");
    }
  }

  public static OneShotReminderId of(String value) {
    return new OneShotReminderId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
