package com.expressai.domain.id;

public record VoiceCallId(String value) {

  public VoiceCallId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("voice call id must not be blank");
    }
  }

  public static VoiceCallId of(String value) {
    return new VoiceCallId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
