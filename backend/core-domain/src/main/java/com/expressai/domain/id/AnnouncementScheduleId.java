package com.expressai.domain.id;

public record AnnouncementScheduleId(String value) {

  public AnnouncementScheduleId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("announcement schedule id must not be blank");
    }
  }

  public static AnnouncementScheduleId of(String value) {
    return new AnnouncementScheduleId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
