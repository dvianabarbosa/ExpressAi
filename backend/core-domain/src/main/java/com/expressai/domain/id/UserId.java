package com.expressai.domain.id;

public record UserId(String value) {

  public UserId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("user id must not be blank");
    }
  }

  public static UserId of(String value) {
    return new UserId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
