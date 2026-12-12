package com.expressai.application.port.out;

/** Exchanges the short-lived Embedded Signup {@code code} (returned by Meta's FB.login callback)
 *  for a business access token, completing the Coexistence onboarding handshake. We do not persist
 *  the returned token — ongoing Cloud API calls use our Tech Provider system-user token — but the
 *  exchange validates that the business consented and surfaces onboarding errors early. */
public interface MetaEmbeddedSignupClient {

  /** @return the business access token Meta returns for the onboarding {@code code}. */
  String exchangeCodeForToken(String code);
}
