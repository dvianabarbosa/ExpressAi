package com.expressai.domain.id;

public record BroadcastId(String value) {

  public BroadcastId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("broadcast id must not be blank");
    }
  }

  public static BroadcastId of(String value) {
    return new BroadcastId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
