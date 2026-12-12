package com.expressai.domain.id;

public record VoiceOrderId(String value) {

  public VoiceOrderId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("voice order id must not be blank");
    }
  }

  public static VoiceOrderId of(String value) {
    return new VoiceOrderId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
