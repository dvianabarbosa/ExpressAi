package com.expressai.domain.id;

public record MessageId(String value) {

  public MessageId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("message id must not be blank");
    }
  }

  public static MessageId of(String value) {
    return new MessageId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
