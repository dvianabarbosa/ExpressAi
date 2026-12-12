package com.expressai.persistence.bot;

/** JSON shape of one weekday's operating window as persisted in the {@code bots.operating_hours}
 *  jsonb column. {@code day} is a {@link java.time.DayOfWeek} name (e.g. "MONDAY"); {@code open}
 *  and {@code close} are {@code "HH:mm"} wall-clock times. Mutable no-arg POJO so Jackson can
 *  deserialize the jsonb column. */
public class OperatingHoursRow {

  private String day;
  private String open;
  private String close;

  public OperatingHoursRow() {}

  public OperatingHoursRow(String day, String open, String close) {
    this.day = day;
    this.open = open;
    this.close = close;
  }

  public String getDay() { return day; }
  public String getOpen() { return open; }
  public String getClose() { return close; }

  public void setDay(String day) { this.day = day; }
  public void setOpen(String open) { this.open = open; }
  public void setClose(String close) { this.close = close; }
}
