package com.expressai.domain.id;

public record ParkingSessionId(String value) {

  public ParkingSessionId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("parking session id must not be blank");
    }
  }

  public static ParkingSessionId of(String value) {
    return new ParkingSessionId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
