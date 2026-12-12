package com.expressai.domain.id;

public record WebChatSessionId(String value) {

  public WebChatSessionId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("web chat session id must not be blank");
    }
  }

  public static WebChatSessionId of(String value) {
    return new WebChatSessionId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
