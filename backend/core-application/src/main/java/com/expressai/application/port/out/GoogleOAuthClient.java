package com.expressai.application.port.out;

import com.expressai.domain.entity.Integration.OAuthTokens;

/** Token exchange + refresh against Google's OAuth endpoint. */
public interface GoogleOAuthClient {

  /**
   * The consent URL. One consent asks for every Google permission the platform uses (Calendar and
   * sending from Gmail), whatever the owner started from.
   *
   * @param loginHint the owner's login email, to pre-select the Google account; may be null
   */
  String buildAuthorizationUrl(String state, String redirectUri, String loginHint);

  /** Tokens plus the set of scopes Google reports as granted ({@code grantedScopes}, null when
   *  Google did not say). */
  OAuthTokens exchangeCode(String code, String redirectUri);

  /** Returns refreshed tokens (refreshToken usually preserved from the previous tokens). */
  OAuthTokens refresh(OAuthTokens current);
}
