package com.expressai.domain.id;

public record BotId(String value) {

  public BotId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("bot id must not be blank");
    }
  }

  public static BotId of(String value) {
    return new BotId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
