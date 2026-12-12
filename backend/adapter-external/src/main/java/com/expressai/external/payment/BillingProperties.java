package com.expressai.external.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Credentials and price catalog for ExpressAi's OWN SaaS subscription billing — a Stripe account
 * that is <strong>completely separate</strong> from the Connect platform credentials in
 * {@link StripeProperties} (which process bot operators' customer payments). The two never share a
 * key: this account collects ExpressAi's subscription revenue, that one routes operators' customer
 * money to their connected accounts.
 *
 * <ul>
 *   <li>{@code apiKey} — secret key ({@code sk_}/{@code rk_}) for the billing account.
 *   <li>{@code webhookSecret} — signing secret for the dedicated billing webhook endpoint
 *       {@code /api/webhooks/stripe/billing} (distinct from the Connect endpoint's secret).
 *   <li>{@code priceBasic} / {@code pricePro} — recurring Price IDs created on the billing account.
 * </ul>
 */
@ConfigurationProperties(prefix = "expressai.billing")
public class BillingProperties {

  private String apiKey = "";
  private String webhookSecret = "";
  private String priceBasic = "";
  private String pricePro = "";

  public String getApiKey() { return apiKey; }
  public String getWebhookSecret() { return webhookSecret; }
  public String getPriceBasic() { return priceBasic; }
  public String getPricePro() { return pricePro; }

  public void setApiKey(String v) { this.apiKey = v == null ? "" : v; }
  public void setWebhookSecret(String v) { this.webhookSecret = v == null ? "" : v; }
  public void setPriceBasic(String v) { this.priceBasic = v == null ? "" : v; }
  public void setPricePro(String v) { this.pricePro = v == null ? "" : v; }

  public boolean isConfigured() {
    return !apiKey.isBlank();
  }
}
