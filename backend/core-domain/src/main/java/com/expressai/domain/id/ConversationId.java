package com.expressai.domain.id;

public record ConversationId(String value) {

  public ConversationId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("conversation id must not be blank");
    }
  }

  public static ConversationId of(String value) {
    return new ConversationId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
