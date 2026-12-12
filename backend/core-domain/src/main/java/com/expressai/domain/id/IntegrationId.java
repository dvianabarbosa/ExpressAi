package com.expressai.domain.id;

public record IntegrationId(String value) {

  public IntegrationId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("integration id must not be blank");
    }
  }

  public static IntegrationId of(String value) {
    return new IntegrationId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
