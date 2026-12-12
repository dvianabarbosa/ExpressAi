package com.expressai.persistence.bot;

/** JSON shape of one weekday's value entry as persisted in the {@code bots.daily_reminder_weekly_values}
 *  jsonb column. {@code day} is a {@link java.time.DayOfWeek} name (e.g. "MONDAY"); {@code value} is
 *  that day's reminder value (e.g. the dish). Mutable no-arg POJO so Jackson can deserialize the
 *  jsonb column. */
public class WeeklyValueRow {

  private String day;
  private String value;
  /** Optional per-ración price in EUR cents for this weekday's dish. Null on legacy rows (and when
   *  the bot uses a single flat price) — Jackson simply omits/ignores it. */
  private Long priceMinor;

  public WeeklyValueRow() {}

  public WeeklyValueRow(String day, String value) {
    this.day = day;
    this.value = value;
  }

  public WeeklyValueRow(String day, String value, Long priceMinor) {
    this.day = day;
    this.value = value;
    this.priceMinor = priceMinor;
  }

  public String getDay() { return day; }
  public String getValue() { return value; }
  public Long getPriceMinor() { return priceMinor; }

  public void setDay(String day) { this.day = day; }
  public void setValue(String value) { this.value = value; }
  public void setPriceMinor(Long priceMinor) { this.priceMinor = priceMinor; }
}
