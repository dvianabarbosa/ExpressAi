package com.expressai.domain.id;

public record AppointmentId(String value) {

  public AppointmentId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("appointment id must not be blank");
    }
  }

  public static AppointmentId of(String value) {
    return new AppointmentId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
