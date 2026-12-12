package com.expressai.domain.id;

public record BroadcastRecipientId(String value) {

  public BroadcastRecipientId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("broadcast recipient id must not be blank");
    }
  }

  public static BroadcastRecipientId of(String value) {
    return new BroadcastRecipientId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
