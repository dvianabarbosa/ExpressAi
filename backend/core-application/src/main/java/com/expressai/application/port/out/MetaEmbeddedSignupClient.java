package com.expressai.application.port.out;

/** Exchanges the short-lived Embedded Signup {@code code} (returned by Meta's FB.login callback)
 *  for a business access token, completing the Coexistence onboarding handshake. We do not persist
 *  the returned token — ongoing Cloud API calls use our Tech Provider system-user token — but the
 *  exchange validates that the business consented and surfaces onboarding errors early. */
public interface MetaEmbeddedSignupClient {

  /** @return the business access token Meta returns for the onboarding {@code code}. */
  String exchangeCodeForToken(String code);

  /** Whether the number is on the WABA, read with the business's own token. The browser sends both
   *  ids, and only this token is limited to what the business shared in this sign-up.
   *  Throws {@link WabaLookupException} when Meta refuses the read or does not answer. */
  boolean grants(String businessToken, String wabaId, String phoneNumberId);
}
