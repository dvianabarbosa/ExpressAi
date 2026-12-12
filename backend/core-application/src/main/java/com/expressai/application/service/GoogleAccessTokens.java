package com.expressai.application.service;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.domain.entity.Integration;
import java.util.Objects;

/**
 * Refresh-on-expiry for a Google OAuth integration's access token. One copy for the three
 * callers (customer chat, owner agent, calendar picker); each builds it from the ports it already
 * holds, so nothing changes in their wiring. A refresh re-{@code connect}s the integration with
 * the new tokens and persists it — the owner's calendar choice survives that on purpose.
 */
public final class GoogleAccessTokens {

  private final IntegrationRepository integrations;
  private final GoogleOAuthClient googleOAuthClient;
  private final Clock clock;

  public GoogleAccessTokens(
      IntegrationRepository integrations, GoogleOAuthClient googleOAuthClient, Clock clock) {
    this.integrations = Objects.requireNonNull(integrations, "integrations");
    this.googleOAuthClient = Objects.requireNonNull(googleOAuthClient, "googleOAuthClient");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  /** @throws java.util.NoSuchElementException when the integration holds no OAuth tokens. */
  public String accessToken(Integration integration) {
    Integration.OAuthTokens tokens = integration.tokens().orElseThrow();
    if (tokens.isExpiredAt(clock.now())) {
      Integration.OAuthTokens refreshed = googleOAuthClient.refresh(tokens);
      integration.connect(refreshed);
      integrations.save(integration);
      return refreshed.accessToken();
    }
    return tokens.accessToken();
  }
}
