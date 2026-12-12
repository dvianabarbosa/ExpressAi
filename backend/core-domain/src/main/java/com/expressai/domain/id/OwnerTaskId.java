package com.expressai.domain.id;

public record OwnerTaskId(String value) {

  public OwnerTaskId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("owner task id must not be blank");
    }
  }

  public static OwnerTaskId of(String value) {
    return new OwnerTaskId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
