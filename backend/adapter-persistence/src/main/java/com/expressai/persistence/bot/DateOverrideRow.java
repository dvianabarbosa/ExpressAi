package com.expressai.persistence.bot;

/** JSON shape of one per-date value override as persisted in the
 *  {@code bots.daily_reminder_date_overrides} jsonb column. {@code date} is an ISO date
 *  (e.g. "2026-06-10"); {@code value} is that date's reminder value, winning over the weekly
 *  rotation. Mutable no-arg POJO so Jackson can deserialize the jsonb column. */
public class DateOverrideRow {

  private String date;
  private String value;
  /** Optional per-ración price in EUR cents for this date's special. Null on legacy rows. */
  private Long priceMinor;

  public DateOverrideRow() {}

  public DateOverrideRow(String date, String value) {
    this.date = date;
    this.value = value;
  }

  public DateOverrideRow(String date, String value, Long priceMinor) {
    this.date = date;
    this.value = value;
    this.priceMinor = priceMinor;
  }

  public String getDate() { return date; }
  public String getValue() { return value; }
  public Long getPriceMinor() { return priceMinor; }

  public void setDate(String date) { this.date = date; }
  public void setValue(String value) { this.value = value; }
  public void setPriceMinor(Long priceMinor) { this.priceMinor = priceMinor; }
}
