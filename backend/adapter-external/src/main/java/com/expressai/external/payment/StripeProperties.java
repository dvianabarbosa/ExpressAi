package com.expressai.external.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Stripe Connect platform credentials. Sourced from env vars in {@code application.yml}:
 *
 * <ul>
 *   <li>{@code apiKey} — platform secret key ({@code sk_...}), used for OAuth code exchange and
 *       future API calls on behalf of connected accounts via the {@code Stripe-Account} header.
 *   <li>{@code webhookSecret} — signing secret for the Connect webhook endpoint registered with
 *       Stripe; HMAC-SHA256 of the raw body must match the {@code Stripe-Signature} header.
 *   <li>{@code connectClientId} — the platform's Connect client id ({@code ca_...}), used to
 *       build the OAuth authorize URL.
 *   <li>{@code oauthRedirectUrl} — the absolute redirect URL registered in the Stripe platform
 *       settings; Stripe redirects the operator back here after OAuth approval.
 * </ul>
 *
 * <p>All four are blank-by-default so the app starts in environments without Stripe configured;
 * the gateway throws on any actual call when blanks are present.
 */
@ConfigurationProperties(prefix = "expressai.stripe")
public class StripeProperties {

  private String apiKey = "";
  private String webhookSecret = "";
  private String connectClientId = "";
  private String oauthRedirectUrl = "";

  public String getApiKey() { return apiKey; }
  public String getWebhookSecret() { return webhookSecret; }
  public String getConnectClientId() { return connectClientId; }
  public String getOauthRedirectUrl() { return oauthRedirectUrl; }

  public void setApiKey(String v) { this.apiKey = v == null ? "" : v; }
  public void setWebhookSecret(String v) { this.webhookSecret = v == null ? "" : v; }
  public void setConnectClientId(String v) { this.connectClientId = v == null ? "" : v; }
  public void setOauthRedirectUrl(String v) { this.oauthRedirectUrl = v == null ? "" : v; }

  public boolean isConfigured() {
    return !apiKey.isBlank()
        && !webhookSecret.isBlank()
        && !connectClientId.isBlank()
        && !oauthRedirectUrl.isBlank();
  }
}
