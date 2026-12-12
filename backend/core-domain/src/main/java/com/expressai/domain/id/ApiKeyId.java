package com.expressai.domain.id;

public record ApiKeyId(String value) {

  public ApiKeyId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("api key id must not be blank");
    }
  }

  public static ApiKeyId of(String value) {
    return new ApiKeyId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
