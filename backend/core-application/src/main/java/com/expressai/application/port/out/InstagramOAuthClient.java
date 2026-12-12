package com.expressai.application.port.out;

/** Client for Business Login for Instagram (Instagram API with Instagram Login): exchanges the
 *  owner's authorization code for tokens and keeps the long-lived token fresh. All calls use the
 *  Instagram App credentials (the Instagram product of the Meta app — NOT the Meta app id). */
public interface InstagramOAuthClient {

  /** Exchanges the redirect's authorization code for a token
   *  ({@code POST https://api.instagram.com/oauth/access_token}). {@code redirectUri} must match
   *  the one used in the authorize URL exactly. {@code expiresInSeconds} is null when Meta's
   *  response carries no {@code expires_in} — historically a 1h short-lived token, but Business
   *  Login has been observed to return an already-long-lived token here. */
  ShortLivedToken exchangeCode(String code, String redirectUri);

  /** Exchanges a short-lived token for a long-lived (60-day) one
   *  ({@code GET /access_token?grant_type=ig_exchange_token}). Throws
   *  {@link TokenNotExchangeableException} when Meta reports the exchange unsupported for this
   *  token — observed for Business Login tokens, which are already long-lived. */
  LongLivedToken exchangeForLongLived(String shortLivedToken);

  /** Refreshes an unexpired long-lived token for another 60 days
   *  ({@code GET /refresh_access_token?grant_type=ig_refresh_token}). Meta rejects tokens
   *  younger than 24h or already expired. */
  LongLivedToken refresh(String longLivedToken);

  /** The token owner's account id and handle ({@code GET /me?fields=user_id,username}). */
  Profile fetchMe(String accessToken);

  record ShortLivedToken(String accessToken, String userId, Long expiresInSeconds) {}

  record LongLivedToken(String accessToken, long expiresInSeconds) {}

  record Profile(String userId, String username) {}

  /** Meta refused {@code ig_exchange_token} for this token (code 100 "Unsupported request") —
   *  the token cannot and need not be exchanged. */
  class TokenNotExchangeableException extends RuntimeException {
    public TokenNotExchangeableException(String message) {
      super(message);
    }
  }
}
