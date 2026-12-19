package com.expressai.spend;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code expressai.spend.*} — prices and alert thresholds for the spend monitor
 *  (spec 2026-09-25-account-spend-monitor). All USD. */
@ConfigurationProperties(prefix = "expressai.spend")
public class SpendProperties {

  /** Operator clock for "today" and "this month". */
  private String zone = "Europe/Madrid";
  /** Anthropic server-side web_search, per search. */
  private double webSearchUsd = 0.01;
  /** Voice calls, per minute, applied at report time to voice_calls.duration_seconds. */
  private double voiceUsdPerMinute = 0.15;
  /** Keyed by the model id the gateway sends. */
  private Map<String, Price> prices = new LinkedHashMap<>();
  private Alerts alerts = new Alerts();
  /** Monthly AI allowance per plan (users.plan), USD, as the operator wrote it: blank means "not
   *  set" (see {@code SpendConfig}); users.spend_cap_micros overrides per account, negative =
   *  uncapped (specs 2026-10-06-spend-cap and ai-allowance). */
  private Map<String, String> monthlyCapsUsd = new LinkedHashMap<>();
  /** Where the owner's spend-cap emails point: the billing page. */
  private String dashboardUrl = "http://localhost:8080/dashboard/billing";

  public static class Price {
    private double inputPerMtok;
    private double outputPerMtok;
    private double cacheReadPerMtok;
    private double cacheWritePerMtok;
    /** Per image, per audio second or per call, depending on the model. */
    private double unitUsd;

    public double getInputPerMtok() { return inputPerMtok; }
    public void setInputPerMtok(double v) { inputPerMtok = v; }
    public double getOutputPerMtok() { return outputPerMtok; }
    public void setOutputPerMtok(double v) { outputPerMtok = v; }
    public double getCacheReadPerMtok() { return cacheReadPerMtok; }
    public void setCacheReadPerMtok(double v) { cacheReadPerMtok = v; }
    public double getCacheWritePerMtok() { return cacheWritePerMtok; }
    public void setCacheWritePerMtok(double v) { cacheWritePerMtok = v; }
    public double getUnitUsd() { return unitUsd; }
    public void setUnitUsd(double v) { unitUsd = v; }
  }

  public static class Alerts {
    private boolean enabled = true;
    /** Operator address for threshold alerts and the digest. Blank: neither is emailed. */
    private String to = "";
    private double dailyUsd = 2;
    private double monthlyUsd = 15;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean v) { enabled = v; }
    public String getTo() { return to; }
    public void setTo(String v) { to = v == null ? "" : v.trim(); }
    public double getDailyUsd() { return dailyUsd; }
    public void setDailyUsd(double v) { dailyUsd = v; }
    public double getMonthlyUsd() { return monthlyUsd; }
    public void setMonthlyUsd(double v) { monthlyUsd = v; }
  }

  public String getZone() { return zone; }
  public void setZone(String v) { zone = v; }
  public double getWebSearchUsd() { return webSearchUsd; }
  public void setWebSearchUsd(double v) { webSearchUsd = v; }
  public double getVoiceUsdPerMinute() { return voiceUsdPerMinute; }
  public void setVoiceUsdPerMinute(double v) { voiceUsdPerMinute = v; }
  public Map<String, Price> getPrices() { return prices; }
  public void setPrices(Map<String, Price> v) { prices = v; }
  public Map<String, String> getMonthlyCapsUsd() { return monthlyCapsUsd; }
  public void setMonthlyCapsUsd(Map<String, String> v) { monthlyCapsUsd = v; }
  public String getDashboardUrl() { return dashboardUrl; }
  public void setDashboardUrl(String v) { dashboardUrl = v; }
  public Alerts getAlerts() { return alerts; }
  public void setAlerts(Alerts v) { alerts = v; }
}
